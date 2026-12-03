package com.turing.efx.refdata;

/** Current snapshot, swapped atomically on reload. */
public final class RefDataHolder {

    private volatile RefData current;

    public RefDataHolder(RefData initial) {
        this.current = initial;
    }

    public RefData get() {
        return current;
    }

    public void replace(RefData next) {
        this.current = next;
    }
}
