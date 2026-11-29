import XCTest
@testable import BiandanMac

/// 回归：番茄钟到点由 ticker 任务自己结束，结束时会取消 ticker（即当前任务），补记不能因此被取消。
@MainActor
final class PomodoroRecordingTests: XCTestCase {
    func testWorkDoesNotInheritCancellation() async {
        let outer = Task { @MainActor () -> (Bool, Bool) in
            withUnsafeCurrentTask { $0?.cancel() }
            let outerCancelled = Task.isCancelled
            let innerCancelled = await PomodoroRecording.uncancelled { Task.isCancelled }
            return (outerCancelled, innerCancelled)
        }
        let (outerCancelled, innerCancelled) = await outer.value
        XCTAssertTrue(outerCancelled, "前提：调用方已被取消")
        XCTAssertFalse(innerCancelled, "补记任务不应继承取消状态")
    }

    func testCancelledCallerStillGetsResult() async {
        let task = Task { @MainActor () -> Int in
            withUnsafeCurrentTask { $0?.cancel() }
            return await PomodoroRecording.uncancelled {
                try? await Task.sleep(for: .milliseconds(10)) // 在被取消的任务里会立即抛错；这里不应抛
                return Task.isCancelled ? -1 : 42
            }
        }
        let value = await task.value
        XCTAssertEqual(value, 42)
    }
}
