import Foundation

struct Song: Codable, Identifiable, Hashable {
    let id: String
    let title: String
    let artist: String
    /// The main upload first, then backups.
    let videoIds: [String]
    /// Seconds.
    let duration: Double

    var cover: URL? { videoIds.first.flatMap { URL(string: "https://i.ytimg.com/vi/\($0)/hqdefault.jpg") } }

    static let all: [Song] = {
        guard let url = Bundle.main.url(forResource: "songs", withExtension: "json"), let data = try? Data(contentsOf: url) else { return [] }
        return (try? JSONDecoder().decode([Song].self, from: data)) ?? []
    }()
}
