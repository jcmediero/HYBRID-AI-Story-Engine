#pragma once

#include <atomic>
#include <cstdint>
#include <utility>

namespace hybrid {

class CancellationEpoch {
public:
    using Epoch = std::uint64_t;

    Epoch capture() const noexcept {
        return cancellation_epoch_.load(std::memory_order_acquire);
    }

    bool activate(Epoch request_epoch) noexcept {
        return activate(request_epoch, []() noexcept {}, []() noexcept {});
    }

    // Hooks let host tests force cancellation at either side of publication.
    // Production uses the no-hook overload above.
    template <typename BeforePublish, typename AfterPublish>
    bool activate(Epoch request_epoch, BeforePublish&& before_publish,
                  AfterPublish&& after_publish)
        noexcept(noexcept(std::declval<BeforePublish&>()()) &&
                 noexcept(std::declval<AfterPublish&>()())) {
        if (cancellation_epoch_.load(std::memory_order_acquire) != request_epoch) {
            return false;
        }
        before_publish();
        active_request_epoch_.store(request_epoch, std::memory_order_release);
        after_publish();
        return cancellation_epoch_.load(std::memory_order_acquire) == request_epoch;
    }

    bool is_cancelled() const noexcept {
        return cancellation_epoch_.load(std::memory_order_acquire) !=
               active_request_epoch_.load(std::memory_order_acquire);
    }

    void cancel() noexcept {
        cancellation_epoch_.fetch_add(1, std::memory_order_acq_rel);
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
