import SwiftUI
import AVFoundation

@main
struct DauXanhApp: App {
    @StateObject private var server = RustServerManager()
    @Environment(\.scenePhase) private var scenePhase

    init() {
        configureAudioSession()
    }

    var body: some Scene {
        WindowGroup {
            ZStack {
                Color(red: 7.0 / 255.0, green: 10.0 / 255.0, blue: 9.0 / 255.0)
                    .ignoresSafeArea()

                if let url = server.localURL {
                    WebPlayerView(url: url, onRetry: { server.startIfNeeded() })
                        .ignoresSafeArea()
                } else if server.failed {
                    VStack(spacing: 14) {
                        Text("Không khởi động được lõi Rust")
                            .font(.headline)
                            .foregroundColor(.white)
                        Text("Chạm để thử lại")
                            .font(.subheadline)
                            .foregroundColor(.white.opacity(0.7))
                        Button("Thử lại") {
                            server.startIfNeeded()
                        }
                        .padding(.horizontal, 22)
                        .padding(.vertical, 10)
                        .background(Color(red: 16.0 / 255.0, green: 185.0 / 255.0, blue: 129.0 / 255.0))
                        .foregroundColor(.black)
                        .clipShape(Capsule())
                    }
                } else {
                    ProgressView()
                        .progressViewStyle(CircularProgressViewStyle(tint: .white))
                        .scaleEffect(1.2)
                }
            }
            .onAppear {
                server.startIfNeeded()
            }
            .onChange(of: scenePhase) { phase in
                if phase == .active {
                    configureAudioSession()
                    server.startIfNeeded()
                }
            }
        }
    }

    private func configureAudioSession() {
        do {
            let session = AVAudioSession.sharedInstance()
            // Playback + mixWithOthers: keeps audio running in background & mixes cleanly with other apps
            try session.setCategory(.playback, mode: .default, options: [.mixWithOthers])
            try session.setActive(true)
        } catch {
            NSLog("DauXanh AVAudioSession error: %@", error.localizedDescription)
        }
    }
}

final class RustServerManager: ObservableObject {
    @Published var localURL: URL?
    @Published var failed: Bool = false

    private var started = false

    func startIfNeeded() {
        if started, localURL != nil { return }
        started = true
        failed = false

        DispatchQueue.global(qos: .userInitiated).async {
            let port = dauxanh_ios_start_server()
            DispatchQueue.main.async {
                if port > 0, let url = URL(string: "http://127.0.0.1:\(port)/?ios=1") {
                    self.localURL = url
                } else {
                    self.started = false
                    self.failed = true
                }
            }
        }
    }
}
