import AVFoundation
import Combine
import MediaPlayer
#if os(iOS)
import UIKit
#endif

/// Plays a list of songs, also with the phone locked. The song after this one is put in line
/// early: iOS stops an app that goes quiet in the background, so there must be no gap.
@MainActor
final class Player: ObservableObject {
    @Published private(set) var song: Song?
    @Published private(set) var isPlaying = false
    @Published private(set) var isLoading = false
    @Published private(set) var time = 0.0
    @Published private(set) var duration = 0.0
    @Published private(set) var problem: String?

    private let songs: [Song]
    private let player = AVQueuePlayer()
    private var lined: [ObjectIdentifier: (index: Int, duration: Double)] = [:]
    private var index = 0
    private var loading: Task<Void, Never>?
    private var lining: Task<Void, Never>?
    private var failures = 0
    private var watches: Set<AnyCancellable> = []
    private var itemWatch: AnyCancellable?
    private var clock: Any?
    private var artwork: (id: String, image: MPMediaItemArtwork)?

    init(songs: [Song]) {
        self.songs = songs
        player.publisher(for: \.timeControlStatus).receive(on: DispatchQueue.main)
            .sink { [weak self] in self?.statusChanged($0) }.store(in: &watches)
        player.publisher(for: \.currentItem).receive(on: DispatchQueue.main)
            .sink { [weak self] in self?.itemChanged($0) }.store(in: &watches)
        clock = player.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 2), queue: .main) { [weak self] now in
            MainActor.assumeIsolated { self?.tick(now.seconds) }
        }
        listenToCalls()
        listenToLockScreen()
    }

    // MARK: Controls

    func play(_ index: Int) {
        guard songs.indices.contains(index) else { return }
        openSession()
        loading?.cancel()
        lining?.cancel()
        player.pause()
        player.removeAllItems()
        lined = [:]
        self.index = index
        song = songs[index]
        duration = songs[index].duration
        time = 0
        problem = nil
        isLoading = true
        showOnLockScreen()
        let awake = stayAwake()
        loading = Task {
            defer { awake() }
            do {
                let item = try await makeItem(index)
                guard !Task.isCancelled else { return }
                player.insert(item, after: nil)
                player.play()
            } catch {
                guard !Task.isCancelled else { return }
                failed(error)
            }
        }
    }

    func toggle() { isPlaying ? pause() : resume() }

    func pause() { player.pause() }

    func resume() {
        openSession()
        if player.currentItem == nil { play(index) } else { player.play() }
    }

    func next() {
        guard !songs.isEmpty else { return }
        // The song in line starts at once.
        if player.items().count > 1 { player.advanceToNextItem(); player.play() } else { play((index + 1) % songs.count) }
    }

    func previous() {
        guard !songs.isEmpty else { return }
        if time > 5 { seek(0) } else { play((index - 1 + songs.count) % songs.count) }
    }

    func seek(_ seconds: Double) {
        let to = min(max(0, seconds), max(0, duration - 1))
        time = to
        player.seek(to: CMTime(seconds: to, preferredTimescale: 600)) { [weak self] _ in
            Task { @MainActor in self?.showOnLockScreen() }
        }
    }

    // MARK: Songs in line

    private func makeItem(_ index: Int) async throws -> AVPlayerItem {
        let link = try await YouTubeAudio.link(for: songs[index])
        let item = AVPlayerItem(url: link.url)
        item.forwardPlaybackEndTime = CMTime(seconds: link.duration, preferredTimescale: 600)
        if !Task.isCancelled { lined[ObjectIdentifier(item)] = (index, link.duration) }
        return item
    }

    private func itemChanged(_ item: AVPlayerItem?) {
        itemWatch = nil
        // The song ended with nothing in line: the next one could not be fetched in time.
        if player.currentItem == nil, !isLoading, problem == nil, duration > 0, time > duration - 2 {
            return play((index + 1) % songs.count)
        }
        // Read again: a quick change may already have replaced it.
        guard let item, item === player.currentItem, let entry = lined[ObjectIdentifier(item)] else { return }
        index = entry.index
        song = songs[index]
        duration = entry.duration
        time = 0
        showOnLockScreen()
        itemWatch = item.publisher(for: \.status).receive(on: DispatchQueue.main).sink { [weak self, weak item] status in
            guard let self, status == .failed else { return }
            self.failed(item?.error ?? NoAudio())
        }
        lineUpNext(after: item)
    }

    private func lineUpNext(after item: AVPlayerItem) {
        lining?.cancel()
        let following = (index + 1) % songs.count
        lining = Task {
            // Tries again while this song plays: the connection may come back.
            for wait in [0, 5, 20, 60] {
                try? await Task.sleep(nanoseconds: UInt64(wait) * 1_000_000_000)
                guard !Task.isCancelled else { return }
                guard let upcoming = try? await makeItem(following) else { continue }
                guard !Task.isCancelled, player.currentItem === item, player.items().count == 1 else { return }
                player.insert(upcoming, after: item)
                return
            }
        }
    }

    private func failed(_ error: Error) {
        failures += 1
        isLoading = false
        let offline = (error as? URLError)?.code == .notConnectedToInternet
        if failures < 4, !offline, songs.count > 1 {
            play((index + 1) % songs.count)
        } else {
            failures = 0
            player.removeAllItems()
            isPlaying = false
            problem = offline ? "No internet connection." : "Could not play: \(error.localizedDescription)"
            showOnLockScreen()
        }
    }

    private func statusChanged(_ status: AVPlayer.TimeControlStatus) {
        isPlaying = status != .paused
        if player.currentItem != nil { isLoading = status == .waitingToPlayAtSpecifiedRate }
        if status == .playing { failures = 0; problem = nil }
        showOnLockScreen()
    }

    private func tick(_ now: Double) {
        guard now.isFinite, player.currentItem != nil else { return }
        time = min(now, duration)
    }

    // MARK: The phone

    private func openSession() {
        #if os(iOS)
        do {
            try AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
            try AVAudioSession.sharedInstance().setActive(true)
        } catch {
            problem = "The phone did not allow sound: \(error.localizedDescription)"
        }
        #endif
    }

    /// Asks for a little time to fetch a song while the phone is locked. Call the result when done.
    private func stayAwake() -> () -> Void {
        #if os(iOS)
        var id = UIBackgroundTaskIdentifier.invalid
        let end = {
            guard id != .invalid else { return }
            UIApplication.shared.endBackgroundTask(id)
            id = .invalid
        }
        id = UIApplication.shared.beginBackgroundTask(expirationHandler: end)
        return end
        #else
        return {}
        #endif
    }

    /// Goes on after a phone call.
    private func listenToCalls() {
        #if os(iOS)
        NotificationCenter.default.publisher(for: AVAudioSession.interruptionNotification).receive(on: DispatchQueue.main).sink { [weak self] note in
            guard let type = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt, type == AVAudioSession.InterruptionType.ended.rawValue,
                  let options = note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt,
                  AVAudioSession.InterruptionOptions(rawValue: options).contains(.shouldResume) else { return }
            self?.resume()
        }.store(in: &watches)
        #endif
    }

    private func listenToLockScreen() {
        let center = MPRemoteCommandCenter.shared()
        func on(_ command: MPRemoteCommand, _ work: @escaping @MainActor (Player) -> Void) {
            command.addTarget { [weak self] _ in
                Task { @MainActor in if let self { work(self) } }
                return .success
            }
        }
        on(center.playCommand) { $0.resume() }
        on(center.pauseCommand) { $0.pause() }
        on(center.togglePlayPauseCommand) { $0.toggle() }
        on(center.nextTrackCommand) { $0.next() }
        on(center.previousTrackCommand) { $0.previous() }
        center.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let to = (event as? MPChangePlaybackPositionCommandEvent)?.positionTime else { return .commandFailed }
            Task { @MainActor in self?.seek(to) }
            return .success
        }
    }

    private func showOnLockScreen() {
        guard let song else { return }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: song.title,
            MPMediaItemPropertyArtist: song.artist,
            MPMediaItemPropertyPlaybackDuration: duration,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: time,
            MPNowPlayingInfoPropertyPlaybackRate: player.timeControlStatus == .playing ? 1.0 : 0.0,
        ]
        if artwork?.id == song.id { info[MPMediaItemPropertyArtwork] = artwork?.image } else { fetchCover(song) }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }

    private var coverAsked: String?
    private func fetchCover(_ song: Song) {
        #if os(iOS)
        guard coverAsked != song.id, let url = song.cover else { return }
        coverAsked = song.id
        Task {
            guard let (data, _) = try? await URLSession.shared.data(from: url), let image = UIImage(data: data), self.song?.id == song.id else { return }
            artwork = (song.id, Self.wrap(image))
            showOnLockScreen()
        }
        #endif
    }

    #if os(iOS)
    /// Outside the main actor, because iOS asks for the picture on a thread of its own.
    private nonisolated static func wrap(_ image: UIImage) -> MPMediaItemArtwork {
        MPMediaItemArtwork(boundsSize: image.size) { _ in image }
    }
    #endif
}
