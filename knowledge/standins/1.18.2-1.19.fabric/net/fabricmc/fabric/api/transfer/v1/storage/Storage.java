package mmt.standin.net.fabricmc.fabric.api.transfer.v1.storage;

import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;

/**
 * Fabric's pre-1.19 transfer storage iteration.
 *
 * Fabric API 0.77.0+1.18.2 wrapped iterator(transaction) in iterable(transaction).
 * In 0.58.0+1.19 Storage implements Iterable itself and its iterator takes no transaction.
 */
public final class Storage {

    private Storage() {}

    public static Iterable iterable(net.fabricmc.fabric.api.transfer.v1.storage.Storage self, TransactionContext transaction) {
        return self;
    }
}
