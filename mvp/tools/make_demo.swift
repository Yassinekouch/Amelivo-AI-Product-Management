import Foundation
import AVFoundation
import AppKit
import QuartzCore
import CoreText

// Preserve the real goal/actions/result, cutting only waits identified by the
// validation runner. Add a presentation frame without altering the phone UI.
guard CommandLine.arguments.count == 4 else { fatalError("Usage: make_demo.swift recording.mp4 edits.json output.mp4") }
let asset = AVURLAsset(url: URL(fileURLWithPath: CommandLine.arguments[1]))
let duration = CMTimeGetSeconds(asset.duration)
let edits = try JSONSerialization.jsonObject(with: Data(contentsOf: URL(fileURLWithPath: CommandLine.arguments[2]))) as! [[String: Double]]
guard let source = asset.tracks(withMediaType: .video).first, duration.isFinite else { fatalError("Invalid recording") }
let composition = AVMutableComposition()
let track = composition.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid)!
var cursor = 0.0
var outputTime = CMTime.zero
var ranges: [(Double, Double)] = []
for edit in edits.sorted(by: { $0["start"]! < $1["start"]! }) {
    let start = max(cursor, min(duration, edit["start"]!))
    let end = max(start, min(duration, edit["end"]!))
    if start > cursor { ranges.append((cursor, start)) }
    cursor = end
}
if cursor < duration { ranges.append((cursor, duration)) }
for (start, end) in ranges where end > start {
    let length = CMTime(seconds: end - start, preferredTimescale: 600)
    try track.insertTimeRange(CMTimeRange(start: CMTime(seconds: start, preferredTimescale: 600), duration: length), of: source, at: outputTime)
    outputTime = CMTimeAdd(outputTime, length)
}
let renderSize = CGSize(width: 1920, height: 1080)
let cream = NSColor(calibratedRed: 1, green: 0.975, blue: 0.945, alpha: 1)
let navy = NSColor(calibratedRed: 0.16, green: 0.24, blue: 0.31, alpha: 1)
let blue = NSColor(calibratedRed: 0.08, green: 0.39, blue: 0.69, alpha: 1)
let peach = NSColor(calibratedRed: 1, green: 0.86, blue: 0.77, alpha: 1)
let yellow = NSColor(calibratedRed: 1, green: 0.82, blue: 0.37, alpha: 1)
let natural = source.naturalSize.applying(source.preferredTransform)
let scale = 950 / abs(natural.height)
// The emulator encoder letterboxes a 1280×2856 screen into 720×1280.
// Remove only those empty side bars; preserve the complete screen content.
let screenRatio: CGFloat = 1280 / 2856
let contentWidth = min(abs(natural.width), abs(natural.height) * screenRatio)
let insetX = (abs(natural.width) - contentWidth) / 2
let phoneWidth = contentWidth * scale
let phoneX: CGFloat = 1360 - phoneWidth / 2
let phoneY: CGFloat = 65
let layerInstruction = AVMutableVideoCompositionLayerInstruction(assetTrack: track)
layerInstruction.setCropRectangle(CGRect(x: insetX, y: 0, width: contentWidth, height: abs(natural.height)), at: .zero)
let transform = source.preferredTransform.concatenating(CGAffineTransform(translationX: -insetX, y: 0)).concatenating(CGAffineTransform(scaleX: scale, y: scale)).concatenating(CGAffineTransform(translationX: phoneX, y: phoneY))
layerInstruction.setTransform(transform, at: .zero)
let instruction = AVMutableVideoCompositionInstruction()
instruction.timeRange = CMTimeRange(start: .zero, duration: outputTime)
instruction.layerInstructions = [layerInstruction]
instruction.backgroundColor = cream.cgColor
let videoComposition = AVMutableVideoComposition()
videoComposition.renderSize = renderSize
videoComposition.frameDuration = CMTime(value: 1, timescale: 30)
videoComposition.instructions = [instruction]
let parent = CALayer()
parent.frame = CGRect(origin: .zero, size: renderSize)
parent.backgroundColor = cream.cgColor
let decoration = CALayer()
decoration.frame = CGRect(x: 1090, y: 100, width: 590, height: 880)
decoration.cornerRadius = 110
decoration.backgroundColor = peach.cgColor
parent.addSublayer(decoration)
let phone = CALayer()
phone.frame = CGRect(x: phoneX - 9, y: phoneY - 9, width: phoneWidth + 18, height: 968)
phone.cornerRadius = 32
phone.backgroundColor = navy.cgColor
phone.shadowColor = navy.cgColor
phone.shadowOpacity = 0.18
phone.shadowRadius = 20
phone.shadowOffset = CGSize(width: 0, height: -8)
parent.addSublayer(phone)
let video = CALayer()
video.frame = parent.frame
parent.addSublayer(video)
func label(_ text: String, _ rect: CGRect, _ size: CGFloat, _ weight: NSFont.Weight = .regular, _ color: NSColor = navy) {
    // Pre-render captions with CoreText: CATextLayer does not reliably draw
    // its fonts in a headless command-line video export on this macOS build.
    let layer = CALayer()
    layer.frame = rect
    let context = CGContext(data: nil, width: Int(rect.width * 2), height: Int(rect.height * 2), bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
    context.scaleBy(x: 2, y: 2)
    let font = CTFontCreateWithName((weight >= .semibold ? "HelveticaNeue-Bold" : "HelveticaNeue") as CFString, size, nil)
    let attributes: [NSAttributedString.Key: Any] = [NSAttributedString.Key(kCTFontAttributeName as String): font, NSAttributedString.Key(kCTForegroundColorAttributeName as String): color.cgColor]
    let framesetter = CTFramesetterCreateWithAttributedString(NSAttributedString(string: text, attributes: attributes))
    let frame = CTFramesetterCreateFrame(framesetter, CFRange(location: 0, length: 0), CGPath(rect: CGRect(origin: .zero, size: rect.size), transform: nil), nil)
    CTFrameDraw(frame, context)
    layer.contents = context.makeImage()
    layer.contentsScale = 2
    parent.addSublayer(layer)
}
let dot = CALayer()
dot.frame = CGRect(x: 112, y: 899, width: 42, height: 42)
dot.cornerRadius = 21
dot.backgroundColor = yellow.cgColor
parent.addSublayer(dot)
let outline = CAShapeLayer()
outline.path = CGPath(roundedRect: CGRect(x: phoneX - 2, y: phoneY - 2, width: phoneWidth + 4, height: 954), cornerWidth: 12, cornerHeight: 12, transform: nil)
outline.fillColor = NSColor.clear.cgColor
outline.strokeColor = navy.withAlphaComponent(0.25).cgColor
outline.lineWidth = 3
parent.addSublayer(outline)
label("Amelivo", CGRect(x: 180, y: 865, width: 700, height: 94), 76, .bold, blue)
label("A friendly hand for\neveryday tasks.", CGRect(x: 112, y: 650, width: 890, height: 180), 64, .semibold)
label("Today’s weather in Geneva", CGRect(x: 112, y: 555, width: 900, height: 68), 42, .medium, blue)
label("01   Ask for help\n\n02   Open the real weather page\n\n03   Read the forecast together", CGRect(x: 112, y: 225, width: 920, height: 290), 35)
label("AI guides. You stay in control.", CGRect(x: 112, y: 130, width: 950, height: 58), 32, .semibold)
label((edits.isEmpty ? "Actual app recording · Verified forecast values" : "Actual app recording · Waiting time shortened")+"\nSilent video for presentation narration", CGRect(x: 112, y: 52, width: 980, height: 65), 22, .regular, NSColor(calibratedWhite: 0.40, alpha: 1))
videoComposition.animationTool = AVVideoCompositionCoreAnimationTool(postProcessingAsVideoLayer: video, in: parent)
let output = URL(fileURLWithPath: CommandLine.arguments[3])
guard !FileManager.default.fileExists(atPath: output.path) else { fatalError("Output exists; choose a new path") }
let exporter = AVAssetExportSession(asset: composition, presetName: AVAssetExportPresetHighestQuality)!
exporter.outputURL = output
exporter.outputFileType = .mp4
exporter.shouldOptimizeForNetworkUse = true
exporter.videoComposition = videoComposition
let done = DispatchSemaphore(value: 0)
exporter.exportAsynchronously { done.signal() }
done.wait()
guard exporter.status == .completed else { fatalError("Export failed: \(String(describing: exporter.error))") }
print("Presentation MP4: \(CMTimeGetSeconds(outputTime)) seconds; original: \(duration) seconds; 1920 × 1080")
