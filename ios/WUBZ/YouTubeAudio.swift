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

enum YouTubeAudio {
    /// Tries each upload of the song in turn. Everything is asked from this phone: no other server is used.
    static func link(for song: Song) async throws -> AudioLink {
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
    static func length(in url: URL) -> Double? {
        let value = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == "dur" }?.value
        return value.flatMap(Double.init).flatMap { $0 > 0 ? $0 : nil }
    }
}
