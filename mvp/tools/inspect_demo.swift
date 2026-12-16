import Foundation
import AVFoundation
import AppKit

// Inspect the actual recording and extract beginning, middle and ending frames.
// This does not alter, shorten or speed up the video.
guard CommandLine.arguments.count == 3 else { fatalError("Usage: inspect_demo.swift video.mp4 frame-directory") }
let asset = AVURLAsset(url: URL(fileURLWithPath: CommandLine.arguments[1]))
let seconds = CMTimeGetSeconds(asset.duration)
guard seconds.isFinite && seconds > 5 else { fatalError("Recording is missing or too short") }
let tracks = asset.tracks(withMediaType: .video)
guard let track = tracks.first else { fatalError("No video track") }
let size = track.naturalSize
print("Recording: \(seconds) seconds, \(Int(size.width)) × \(Int(size.height)), audio tracks: \(asset.tracks(withMediaType: .audio).count)")
let directory = URL(fileURLWithPath: CommandLine.arguments[2], isDirectory: true)
try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
let generator = AVAssetImageGenerator(asset: asset)
generator.appliesPreferredTrackTransform = true
for (index, time) in [1.0, seconds * 0.35, seconds * 0.7, max(1, seconds - 5)].enumerated() {
    let image = try generator.copyCGImage(at: CMTime(seconds: time, preferredTimescale: 600), actualTime: nil)
    let bitmap = NSBitmapImageRep(cgImage: image)
    guard let png = bitmap.representation(using: .png, properties: [:]) else { fatalError("Cannot render recording frame") }
    try png.write(to: directory.appendingPathComponent("frame-\(index + 1).png"))
}
