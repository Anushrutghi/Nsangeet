import Foundation

struct Song {
    let id: String
    let title: String
    let artist: String
    /// The main upload first, then backups.
    let videoIds: [String]
    /// Seconds.
    let duration: Double
    /// The song as the website wrote it, to hand back unchanged.
    let raw: [String: Any]

    init?(_ value: Any?) {
        guard let raw = value as? [String: Any], let id = raw["id"] as? String, let videoIds = raw["videoIds"] as? [String], !videoIds.isEmpty else { return nil }
        self.id = id
        self.videoIds = videoIds
        self.raw = raw
        title = raw["title"] as? String ?? ""
        artist = raw["artist"] as? String ?? ""
        duration = raw["duration"] as? Double ?? 0
    }

    static func list(_ value: Any?) -> [Song] { (value as? [Any] ?? []).compactMap(Song.init) }

    var cover: URL? { URL(string: "https://i.ytimg.com/vi/\(videoIds[0])/hqdefault.jpg") }
}
