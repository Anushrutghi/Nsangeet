import SwiftUI

@main
struct WubzApp: App {
    @StateObject private var web = Web(player: Player())
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            // Below the clock, as on the home screen, and down to the edge.
            WebScreen(web: web).ignoresSafeArea(.container, edges: .bottom).ignoresSafeArea(.keyboard)
                .background(Color(red: 0.031, green: 0.043, blue: 0.078).ignoresSafeArea())
                .overlay { if web.offline { Offline { web.open() } } }
                .preferredColorScheme(.dark)
        }
        .onChange(of: phase) { web.awake = $0 != .background }
    }
}

private struct WebScreen: UIViewRepresentable {
    let web: Web
    func makeUIView(context: Context) -> UIView { web.view }
    func updateUIView(_ view: UIView, context: Context) {}
}

private struct Offline: View {
    let again: () -> Void

    var body: some View {
        VStack(spacing: 16) {
            Text("WUBZ can’t be reached.").font(.headline)
            Button("Try again", action: again).buttonStyle(.borderedProminent)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(.black)
    }
}
