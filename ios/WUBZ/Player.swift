import AVFoundation
import Combine
import MediaPlayer
#if os(iOS)
import UIKit
#endif

/// Plays YouTube's songs, also with the phone locked. The website says what to play and what follows;
/// from there this goes on by itself. The next song is fetched early: iOS stops an app that goes quiet
/// in the background, so there must be no gap.
@MainActor
final class Player {
    private enum State: String { case loading, playing, paused, ended, failed }
    private struct Entry { let song: Song; let duration: Double }

    /// The website is told.
    var onChange: () -> Void = {}
    private(set) var song: Song?

    private var number = 0
    private var wants = false
    private var state = State.paused
    private var start = 0.0
    /// Where a jump that is under way will land.
    private var target: Double?
    private var jumps = 0
    private var duration = 0.0
    private var rate = 1.0
    private var problem: String?

    private var line: [Song] = []
    private var past: [Song] = []
    private var passed: [String] = []
    private var times = 1
    private var rounds = 0
    private var one = false
    private var loop: ClosedRange<Double>?
    private var sleepAt: Date?

    private let player = AVQueuePlayer()
    private var entries: [ObjectIdentifier: Entry] = [:]
    private var fetching: Task<Void, Never>?
    private var lining: Task<Void, Never>?
    /// Uploads that don't play.
    private var bad: Set<String> = []
    private var failures = 0
    private var refetched = false
    private var interrupted = false
    private var watches: Set<AnyCancellable> = []
    private var itemWatch: AnyCancellable?
    private var clock: Any?
    private var artwork: (id: String, image: MPMediaItemArtwork)?
    private var coverAsked: String?

    init() {
        player.publisher(for: \.timeControlStatus).receive(on: DispatchQueue.main)
            .sink { [weak self] _ in self?.statusChanged() }.store(in: &watches)
        player.publisher(for: \.currentItem).receive(on: DispatchQueue.main)
            .sink { [weak self] _ in self?.itemChanged() }.store(in: &watches)
        NotificationCenter.default.publisher(for: AVPlayerItem.didPlayToEndTimeNotification).receive(on: DispatchQueue.main)
            .sink { [weak self] in self?.finished($0.object as? AVPlayerItem) }.store(in: &watches)
        NotificationCenter.default.publisher(for: AVPlayerItem.failedToPlayToEndTimeNotification).receive(on: DispatchQueue.main)
            .sink { [weak self] in
                let error = $0.userInfo?[AVPlayerItemFailedToPlayToEndTimeErrorKey] as? Error
                self?.broke($0.object as? AVPlayerItem, error)
            }.store(in: &watches)
        clock = player.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 4), queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.tick() }
        }
        listenToThePhone()
        listenToLockScreen()
    }

    /// For the website, as `Report` in app/lib/phone.ts.
    func report() -> [String: Any] {
        defer { passed = [] }
        return ["load": number, "song": song?.raw ?? NSNull(), "state": state.rawValue, "wants": wants, "time": time, "duration": duration, "rate": rate,
                "at": Date().timeIntervalSince1970 * 1000, "rounds": rounds, "passed": passed, "problem": problem ?? NSNull()]
    }

    /// For a new page, as `Hello` in app/lib/phone.ts.
    func hello() -> [String: Any] {
        report().merging(["line": line.map(\.raw), "past": past.suffix(20).map(\.raw)]) { $1 }
    }

    /// Seconds into the song.
    var time: Double {
        if let target { return target }
        guard let item = player.currentItem, entries[ObjectIdentifier(item)] != nil, item.status == .readyToPlay else { return start }
        let now = player.currentTime().seconds
        return now.isFinite ? min(max(0, now), max(duration, 0)) : start
    }

    // MARK: Controls

    func load(_ song: Song, number: Int, play: Bool, at: Double, rate: Double, past: [Song]) {
        self.number = number
        self.past = past
        self.rate = rate
        line = []
        loop = nil
        failures = 0
        begin(song, play: play, at: at)
    }

    func setLine(after id: String, songs: [Song], times: Int, one: Bool, loop: ClosedRange<Double>?, sleepAt: Date?) {
        self.sleepAt = sleepAt
        // About a song that is over.
        guard id == song?.id else { return }
        self.times = times
        self.one = one
        self.loop = loop
        line = songs.filter { !bad.contains($0.id) }
        setEnd()
        lineUp()
    }

    func resume() {
        guard let song else { return }
        wants = true
        problem = nil
        openSession()
        if player.currentItem != nil {
            player.playImmediately(atRate: Float(rate))
            statusChanged()
        } else if fetching == nil {
            begin(song, play: true, at: state == .ended ? 0 : start)
        } else {
            changed()
        }
    }

    func pause() {
        wants = false
        interrupted = false
        player.pause()
        statusChanged()
    }

    func stop(number: Int) {
        self.number = number
        wants = false
        clear()
        song = nil
        line = []
        state = .paused
        #if os(iOS)
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
        #endif
    }

    func next() {
        guard let following = line.first else { return }
        wants = true
        openSession()
        if let waiting = waiting, entries[ObjectIdentifier(waiting)]?.song.id == following.id {
            // The song in line starts at once.
            player.advanceToNextItem()
            player.playImmediately(atRate: Float(rate))
        } else {
            goOn(to: following)
            begin(following, play: true, at: 0)
        }
    }

    func previous() {
        guard let song else { return }
        guard time <= 5, let before = past.popLast() else { return seek(0) }
        line.insert(song, at: 0)
        passed.append(before.id)
        begin(before, play: true, at: 0)
    }

    func seek(_ seconds: Double) {
        let to = min(max(0, seconds), max(0, duration - 1))
        start = to
        guard player.currentItem != nil else { return changed() }
        target = to
        jumps += 1
        let jump = jumps
        changed()
        player.seek(to: CMTime(seconds: to, preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero) { [weak self] _ in
            Task { @MainActor in
                guard let self, self.jumps == jump else { return }
                self.target = nil
                self.changed()
            }
        }
    }

    func setRate(_ rate: Double) {
        self.rate = rate
        player.defaultRate = Float(rate)
        if player.timeControlStatus != .paused { player.rate = Float(rate) }
        changed()
    }

    func setVolume(_ volume: Double) { player.volume = Float(min(1, max(0, volume))) }

    // MARK: Songs

    private var waiting: AVPlayerItem? { player.items().first { $0 !== player.currentItem } }

    private func clear() {
        fetching?.cancel()
        fetching = nil
        lining?.cancel()
        lining = nil
        itemWatch = nil
        target = nil
        jumps += 1
        player.pause()
        entries = [:]
        player.removeAllItems()
    }

    private func begin(_ song: Song, play: Bool, at: Double, again: Bool = false) {
        clear()
        if !again { rounds = 0; refetched = false }
        self.song = song
        duration = song.duration
        start = at
        wants = play
        problem = nil
        state = .loading
        if play { openSession() }
        changed()
        let awake = stayAwake()
        fetching = Task {
            defer { awake() }
            do {
                let item = try await makeItem(song)
                guard !Task.isCancelled else { return }
                if start > 0 { await item.seek(to: CMTime(seconds: start, preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero) }
                guard !Task.isCancelled else { return }
                fetching = nil
                player.insert(item, after: nil)
                if wants { player.playImmediately(atRate: Float(rate)) }
                statusChanged()
            } catch {
                guard !Task.isCancelled else { return }
                fetching = nil
                failed(error)
            }
        }
    }

    private func makeItem(_ song: Song) async throws -> AVPlayerItem {
        let link = try await YouTubeAudio.link(for: song)
        try Task.checkCancellation()
        let item = AVPlayerItem(url: link.url)
        item.audioTimePitchAlgorithm = .timeDomain
        item.forwardPlaybackEndTime = CMTime(seconds: link.duration, preferredTimescale: 600)
        entries[ObjectIdentifier(item)] = Entry(song: song, duration: link.duration)
        return item
    }

    /// Another song is on: keeps the books.
    private func goOn(to next: Song) {
        if let song { past.append(song) }
        if past.count > 50 { past.removeFirst() }
        if let i = line.firstIndex(where: { $0.id == next.id }) { line.removeFirst(i + 1) }
        passed.append(next.id)
        rounds = 0
        times = 1
        loop = nil
        refetched = false
    }

    private func itemChanged() {
        itemWatch = nil
        guard let item = player.currentItem, let entry = entries[ObjectIdentifier(item)] else { return }
        if entry.song.id != song?.id {
            goOn(to: entry.song)
            song = entry.song
            start = 0
            target = nil
            jumps += 1
        }
        duration = entry.duration
        entries = entries.filter { id, _ in player.items().contains { ObjectIdentifier($0) == id } }
        setEnd()
        itemWatch = item.publisher(for: \.status).receive(on: DispatchQueue.main).sink { [weak self, weak item] status in
            guard let self else { return }
            if status == .failed { self.broke(item, item?.error) }
            if status == .readyToPlay { self.lineUp() }
        }
        statusChanged()
    }

    private func lineUp() {
        guard let item = player.currentItem, item.status == .readyToPlay else { return }
        if let waiting {
            if entries[ObjectIdentifier(waiting)]?.song.id == line.first?.id { return }
            player.remove(waiting)
        }
        lining?.cancel()
        guard line.first != nil else { return }
        lining = Task {
            var wait: UInt64 = 0
            while !Task.isCancelled, player.currentItem === item, waiting == nil, let following = line.first {
                try? await Task.sleep(nanoseconds: wait * 1_000_000_000)
                guard !Task.isCancelled else { return }
                do {
                    let upcoming = try await makeItem(following)
                    guard !Task.isCancelled, player.currentItem === item, waiting == nil, line.first?.id == following.id else { return }
                    player.insert(upcoming, after: item)
                    return
                } catch {
                    guard !Task.isCancelled else { return }
                    // Without a connection, try again later. Otherwise the song itself can't be played: pass it over.
                    if !(error is URLError) {
                        bad.insert(following.id)
                        line.removeAll { $0.id == following.id }
                    }
                    wait = min(60, wait + 5)
                }
            }
        }
    }

    /// Whether the song plays another round when it ends.
    private var repeats: Bool { one || rounds + 1 < times }
    private func setEnd() { player.actionAtItemEnd = repeats ? .pause : .advance }

    private func finished(_ item: AVPlayerItem?) {
        guard let item, let entry = entries[ObjectIdentifier(item)], entry.song.id == song?.id else { return }
        // The song in line has already begun.
        if let current = player.currentItem, current !== item { return }
        if repeats, player.currentItem === item {
            if !one { rounds += 1 }
            player.seek(to: .zero) { [weak self] _ in
                Task { @MainActor in
                    guard let self, self.player.currentItem === item else { return }
                    // Not before: at its end, a song that may advance does so at once.
                    self.setEnd()
                    guard self.wants else { return }
                    self.player.playImmediately(atRate: Float(self.rate))
                    self.changed()
                }
            }
            return
        }
        guard waiting == nil else { return }
        if let following = line.first {
            goOn(to: following)
            begin(following, play: true, at: 0)
        } else {
            clear()
            wants = false
            start = 0
            state = .ended
            changed()
        }
    }

    /// A song stopped in the middle. Links only work for some hours, so a new one is tried first.
    private func broke(_ item: AVPlayerItem?, _ error: Error?) {
        guard let item, item === player.currentItem, let song else { return }
        YouTubeAudio.forget(song)
        if refetched { return failed(error ?? NoAudio()) }
        let at = time
        refetched = true
        begin(song, play: wants, at: at, again: true)
    }

    private func failed(_ error: Error) {
        failures += 1
        let offline = error is URLError
        if !offline, let song { bad.insert(song.id) }
        line.removeAll { bad.contains($0.id) }
        if !offline, wants, failures < 4, let following = line.first {
            goOn(to: following)
            begin(following, play: true, at: 0)
            return
        }
        clear()
        // A song that was only got ready says nothing until it is asked for.
        problem = offline ? "No connection to YouTube." : "This song could not be played."
        state = wants ? .failed : .paused
        wants = false
        changed()
    }

    private func statusChanged() {
        guard song != nil else { return }
        if player.currentItem != nil {
            switch player.timeControlStatus {
            case .playing: state = .playing; failures = 0; problem = nil
            case .waitingToPlayAtSpecifiedRate: state = .loading
            default: state = .paused
            }
        } else if fetching != nil {
            state = .loading
        }
        changed()
    }

    private func tick() {
        if let sleepAt, Date() >= sleepAt {
            self.sleepAt = nil
            pause()
        }
        if let loop, state == .playing, time >= min(loop.upperBound, duration - 0.5) { seek(loop.lowerBound) }
    }

    private func changed() {
        showOnLockScreen()
        onChange()
    }

    // MARK: The phone

    private func openSession() {
        #if os(iOS)
        do {
            try AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
            try AVAudioSession.sharedInstance().setActive(true)
        } catch {
            problem = "The phone did not allow sound."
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

    private func listenToThePhone() {
        #if os(iOS)
        NotificationCenter.default.publisher(for: AVAudioSession.interruptionNotification).receive(on: DispatchQueue.main).sink { [weak self] note in
            guard let self, let type = (note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt).flatMap(AVAudioSession.InterruptionType.init) else { return }
            if type == .began {
                // A call, or another app's sound.
                let was = self.wants
                self.pause()
                self.interrupted = was
            } else if self.interrupted {
                self.interrupted = false
                let options = AVAudioSession.InterruptionOptions(rawValue: note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0)
                if options.contains(.shouldResume) { self.resume() }
            }
        }.store(in: &watches)
        // Headphones were pulled out.
        NotificationCenter.default.publisher(for: AVAudioSession.routeChangeNotification).receive(on: DispatchQueue.main).sink { [weak self] note in
            guard note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue else { return }
            self?.pause()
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
        on(center.togglePlayPauseCommand) { $0.wants ? $0.pause() : $0.resume() }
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
            MPNowPlayingInfoPropertyPlaybackRate: state == .playing ? rate : 0.0,
        ]
        if artwork?.id == song.id { info[MPMediaItemPropertyArtwork] = artwork?.image } else { fetchCover(song) }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }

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
