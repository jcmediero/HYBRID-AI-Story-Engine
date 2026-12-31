#pragma once

#include <atomic>
#include <cstdint>

namespace hybrid {

class CancellationEpoch {
public:
    using Epoch = std::uint64_t;

    // Reserve a unique epoch for every request, not merely the current
    // cancellation generation. This prevents a delayed callback from a normally
    // completed request from matching the next request's epoch.
    Epoch capture() noexcept {
        return cancellation_epoch_.fetch_add(1, std::memory_order_acq_rel) + 1;
    }

    bool activate(Epoch request_epoch) noexcept {
        if (cancellation_epoch_.load(std::memory_order_acquire) != request_epoch) {
            return false;
        }
        active_request_epoch_.store(request_epoch, std::memory_order_release);
        return cancellation_epoch_.load(std::memory_order_acquire) == request_epoch;
    }

    bool is_cancelled() const noexcept {
        return cancellation_epoch_.load(std::memory_order_acquire) !=
               active_request_epoch_.load(std::memory_order_acquire);
    }

    void cancel() noexcept {
        cancellation_epoch_.fetch_add(1, std::memory_order_acq_rel);
    }

    bool cancel_if_current(Epoch request_epoch) noexcept {
        Epoch expected = request_epoch;
        return cancellation_epoch_.compare_exchange_strong(
            expected, request_epoch + 1,
            std::memory_order_acq_rel, std::memory_order_acquire);
    }

private:
    std::atomic<Epoch> cancellation_epoch_{0};
    std::atomic<Epoch> active_request_epoch_{0};
};

inline bool cancellation_abort_callback(void * user_data) noexcept {
    auto * cancellation = static_cast<CancellationEpoch *>(user_data);
    return cancellation && cancellation->is_cancelled();
}

}  // namespace hybrid
