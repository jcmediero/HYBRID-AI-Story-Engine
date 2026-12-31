#include "../cancellation_epoch.h"
#include <cassert>
#include <iostream>
using hybrid::CancellationEpoch;
int main() {
    {
        CancellationEpoch c; auto r=c.capture(); c.cancel(); assert(!c.activate(r));
    }
    {
        CancellationEpoch c; auto r=c.capture(); assert(c.activate(r));
        assert(!hybrid::cancellation_abort_callback(&c)); c.cancel();
        assert(hybrid::cancellation_abort_callback(&c));
    }
    {
        CancellationEpoch c; auto old=c.capture(); assert(c.activate(old)); c.cancel();
        auto next=c.capture(); assert(next!=old); assert(c.activate(next));
        assert(!c.is_cancelled()); assert(!c.cancel_if_current(old));
        assert(!c.is_cancelled()); assert(c.cancel_if_current(next)); assert(c.is_cancelled());
    }
    {
        CancellationEpoch c; auto r=c.capture(); assert(c.activate(r));
        auto next=c.capture(); assert(next!=r); assert(!c.cancel_if_current(r));
        assert(c.activate(next)); assert(!c.is_cancelled());
    }
    {
        CancellationEpoch c; auto r=c.capture(); c.cancel(); c.cancel();
        assert(!c.activate(r)); assert(c.is_cancelled());
    }
    std::cout << "CancellationEpoch: 5 tests passed\n";
}
