#include "../cancellation_epoch.h"

#include <cassert>
#include <cstdint>
#include <iostream>

using hybrid::CancellationEpoch;

void queued_request_is_rejected_after_cancellation() {
    CancellationEpoch cancellation;
    const auto queued_epoch = cancellation.capture();
    cancellation.cancel();
    assert(!cancellation.activate(queued_epoch));
}

void cancellation_between_validation_and_publication_rejects_request() {
    CancellationEpoch cancellation;
    const auto request_epoch = cancellation.capture();
    bool hook_ran = false;

    const bool activated = cancellation.activate(
        request_epoch,
        [&]() noexcept {
            hook_ran = true;
            cancellation.cancel();
        },
        []() noexcept {});

    assert(hook_ran);
    assert(!activated);
    assert(cancellation.is_cancelled());
}

void cancellation_after_publication_is_observed_before_activation_returns() {
    CancellationEpoch cancellation;
    const auto request_epoch = cancellation.capture();
    bool hook_ran = false;

    const bool activated = cancellation.activate(
        request_epoch,
        []() noexcept {},
        [&]() noexcept {
            hook_ran = true;
            cancellation.cancel();
        });

    assert(hook_ran);
    assert(!activated);
    assert(cancellation.is_cancelled());
}

void new_request_does_not_inherit_previous_cancellation() {
    CancellationEpoch cancellation;
    const auto old_epoch = cancellation.capture();
    cancellation.cancel();

    const auto new_epoch = cancellation.capture();
    assert(new_epoch != old_epoch);
    assert(cancellation.activate(new_epoch));
    assert(!cancellation.is_cancelled());
}

void active_request_observes_cancellation() {
    CancellationEpoch cancellation;
    const auto request_epoch = cancellation.capture();
    assert(cancellation.activate(request_epoch));
    assert(!cancellation.is_cancelled());

    cancellation.cancel();
    assert(cancellation.is_cancelled());
}

void llama_abort_callback_predicate_tracks_active_request() {
    CancellationEpoch cancellation;
    const auto request_epoch = cancellation.capture();
    assert(cancellation.activate(request_epoch));
    assert(!hybrid::cancellation_abort_callback(&cancellation));

    cancellation.cancel();
    assert(hybrid::cancellation_abort_callback(&cancellation));
}

void repeated_cancellations_keep_active_request_invalidated() {
    CancellationEpoch cancellation;
    const auto request_epoch = cancellation.capture();
    assert(cancellation.activate(request_epoch));

    cancellation.cancel();
    cancellation.cancel();

    assert(cancellation.is_cancelled());
    assert(!cancellation.activate(request_epoch));
}

int main() {
    queued_request_is_rejected_after_cancellation();
    cancellation_between_validation_and_publication_rejects_request();
    cancellation_after_publication_is_observed_before_activation_returns();
    new_request_does_not_inherit_previous_cancellation();
    active_request_observes_cancellation();
    llama_abort_callback_predicate_tracks_active_request();
    repeated_cancellations_keep_active_request_invalidated();
    std::cout << "CancellationEpoch: 7 tests passed\n";
    return 0;
}
