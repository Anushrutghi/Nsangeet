import Foundation
import YouTubeKit

/// A direct link to a song's sound.
struct AudioLink {
    let url: URL
    /// Seconds. AVPlayer reads YouTube's files as twice as long as they are, so the length comes from here.
    let duration: Double
}

struct NoAudio: LocalizedError {
    var errorDescription: String? { "YouTube gave no sound for this song." }
}

@MainActor
enum YouTubeAudio {
    /// Links that still work, so a song that was played before starts at once.
    private static var known: [String: (link: AudioLink, until: Date)] = [:]

    /// The link did not play: ask for a new one next time.
    static func forget(_ song: Song) { known[song.id] = nil }

    static func link(for song: Song) async throws -> AudioLink {
        if let had = known[song.id], had.until > Date() { return had.link }
        let link = try await fetch(song)
        // YouTube writes into its links when they end. A song must still fit in before that.
        if let until = number("expire", in: link.url) {
            known = known.filter { $0.value.until > Date() }
            known[song.id] = (link, Date(timeIntervalSince1970: until - link.duration - 600))
        }
        return link
    }

    /// Tries each upload of the song in turn. Everything is asked from this phone: no other server is used.
    private static func fetch(_ song: Song) async throws -> AudioLink {
        var failure: Error = NoAudio()
        for id in song.videoIds {
            do {
                let streams = try await YouTube(videoID: id, methods: [.local]).streams
                // iPhones play M4A.
                guard let best = streams.filterAudioOnly().filter({ $0.fileExtension == .m4a }).highestAudioBitrateStream() else { continue }
                try await best.waitUntilAvailable()
                return AudioLink(url: best.url, duration: length(in: best.url) ?? song.duration)
            } catch {
                try Task.checkCancellation()
                failure = error
                // Offline: the other uploads would fail too.
                if (error as? URLError)?.code == .notConnectedToInternet { break }
            }
        }
        throw failure
    }

    /// YouTube writes the length into its links.
    static func length(in url: URL) -> Double? { number("dur", in: url) }

    private static func number(_ name: String, in url: URL) -> Double? {
        let value = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == name }?.value
        return value.flatMap(Double.init).flatMap { $0 > 0 ? $0 : nil }
    }
}
