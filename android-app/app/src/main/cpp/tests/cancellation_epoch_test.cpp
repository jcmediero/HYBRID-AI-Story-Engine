#include "../cancellation_epoch.h"

#include <cassert>
#include <iostream>

using hybrid::CancellationEpoch;

void cancellation_before_activation_rejects_queued_request() {
    CancellationEpoch cancellation;
    const auto request = cancellation.capture();
    cancellation.cancel();
    assert(!cancellation.activate(request));
}

void cancellation_after_activation_is_seen_by_abort_callback() {
    CancellationEpoch cancellation;
    const auto request = cancellation.capture();
    assert(cancellation.activate(request));
    assert(!hybrid::cancellation_abort_callback(&cancellation));
    cancellation.cancel();
    assert(hybrid::cancellation_abort_callback(&cancellation));
}

void a_new_request_does_not_inherit_previous_cancellation() {
    CancellationEpoch cancellation;
    const auto old_request = cancellation.capture();
    assert(cancellation.activate(old_request));
    cancellation.cancel();

    const auto new_request = cancellation.capture();
    assert(new_request != old_request);
    assert(cancellation.activate(new_request));
    assert(!cancellation.is_cancelled());
}

void cancellation_between_capture_and_activation_is_not_lost() {
    CancellationEpoch cancellation;
    const auto request = cancellation.capture();
    cancellation.cancel();
    assert(!cancellation.activate(request));
    assert(cancellation.is_cancelled());
}

void repeated_cancellation_keeps_old_request_invalidated() {
    CancellationEpoch cancellation;
    const auto request = cancellation.capture();
    assert(cancellation.activate(request));
    cancellation.cancel();
    cancellation.cancel();
    assert(cancellation.is_cancelled());
    assert(!cancellation.activate(request));
}

void cancellation_can_arrive_after_activation_publication() {
    CancellationEpoch cancellation;
    const auto request = cancellation.capture();
    assert(cancellation.activate(request));
    cancellation.cancel();
    assert(cancellation.is_cancelled());
}

void stale_request_cannot_cancel_new_request() {
    CancellationEpoch cancellation;
    const auto old_request = cancellation.capture();
    assert(cancellation.activate(old_request));
    cancellation.cancel();

    const auto new_request = cancellation.capture();
    assert(cancellation.activate(new_request));
    assert(!cancellation.cancel_if_current(old_request));
    assert(!cancellation.is_cancelled());
    assert(cancellation.cancel_if_current(new_request));
    assert(cancellation.is_cancelled());
}

void stale_callback_cannot_cancel_request_after_normal_completion() {
    CancellationEpoch cancellation;
    const auto completed_request = cancellation.capture();
    assert(cancellation.activate(completed_request));

    // The old request finishes without cancellation. The next capture must still
    // have a distinct identity before its native activation.
    const auto next_request = cancellation.capture();
    assert(next_request != completed_request);
    assert(!cancellation.cancel_if_current(completed_request));
    assert(cancellation.activate(next_request));
    assert(!cancellation.is_cancelled());
}

int main() {
    cancellation_before_activation_rejects_queued_request();
    cancellation_after_activation_is_seen_by_abort_callback();
    a_new_request_does_not_inherit_previous_cancellation();
    cancellation_between_capture_and_activation_is_not_lost();
    repeated_cancellation_keeps_old_request_invalidated();
    cancellation_can_arrive_after_activation_publication();
    stale_request_cannot_cancel_new_request();
    stale_callback_cannot_cancel_request_after_normal_completion();
    std::cout << "CancellationEpoch: 8 tests passed\n";
    return 0;
}
