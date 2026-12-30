import SwiftUI

@main
struct WubzApp: App {
    @StateObject private var player = Player(songs: Song.all)

    var body: some Scene {
        WindowGroup {
            SongList(songs: Song.all).environmentObject(player).preferredColorScheme(.dark)
        }
    }
}
