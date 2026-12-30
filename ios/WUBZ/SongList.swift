import SwiftUI

struct SongList: View {
    let songs: [Song]
    @EnvironmentObject private var player: Player

    var body: some View {
        NavigationStack {
            List(Array(songs.enumerated()), id: \.element.id) { index, song in
                Button { player.play(index) } label: {
                    HStack(spacing: 12) {
                        AsyncImage(url: song.cover) { $0.resizable().scaledToFill() } placeholder: { Color.gray.opacity(0.3) }
                            .frame(width: 48, height: 48)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                        VStack(alignment: .leading) {
                            Text(song.title).foregroundColor(player.song == song ? .accentColor : .primary)
                            Text(song.artist).font(.caption).foregroundColor(.secondary)
                        }
                        .lineLimit(1)
                    }
                }
            }
            .listStyle(.plain)
            .navigationTitle("WUBZ")
            .safeAreaInset(edge: .bottom) { if player.song != nil { NowPlaying() } }
        }
    }
}

private struct NowPlaying: View {
    @EnvironmentObject private var player: Player
    /// Where the finger holds the slider, while it does.
    @State private var held: Double?

    var body: some View {
        VStack(spacing: 8) {
            Text(player.song?.title ?? "").font(.headline).lineLimit(1)
            if let problem = player.problem {
                Text(problem).font(.caption).foregroundColor(.red)
            }
            Slider(value: Binding(get: { held ?? player.time }, set: { held = $0 }), in: 0...max(1, player.duration)) { editing in
                if !editing, let to = held { player.seek(to); held = nil }
            }
            .accessibilityLabel("Position")
            HStack(spacing: 44) {
                Button { player.previous() } label: { Image(systemName: "backward.fill") }.accessibilityLabel("Previous")
                Button { player.toggle() } label: {
                    if player.isLoading { ProgressView() } else { Image(systemName: player.isPlaying ? "pause.fill" : "play.fill") }
                }
                .frame(width: 44, height: 44)
                .accessibilityLabel(player.isPlaying ? "Pause" : "Play")
                Button { player.next() } label: { Image(systemName: "forward.fill") }.accessibilityLabel("Next")
            }
            .font(.title2)
        }
        .padding()
        .background(.ultraThinMaterial)
    }
}
