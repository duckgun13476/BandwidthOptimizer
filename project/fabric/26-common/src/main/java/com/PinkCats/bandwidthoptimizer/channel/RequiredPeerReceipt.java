package com.PinkCats.bandwidthoptimizer.channel;

/** Acceptance is scoped to a single client configuration listener, including after proxy switches. */
public interface RequiredPeerReceipt {
    void bandwidthoptimizer$acceptPeer();
}
