package com.brandon3055.draconicevolution.lib;

import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jetbrains.annotations.Nullable;

/**
 * Core Monitor per-tick budget for one energy core, shared by all its pylons.
 * <p>
 * Plain Java (no level, no config): the caller passes the game time and the limit.
 * Spending inside a transaction is journaled, so a transfer that is rolled back
 * (a simulation, or an aborted outer transaction) gives its budget back, while
 * two transfers in the same transaction still see each other's spending.
 * A limit of 0 or less means no limit.
 */
public final class CoreBudget {
    private long tick = -1, usedIn, usedOut;

    private final SnapshotJournal<long[]> journal = new SnapshotJournal<>() {
        @Override
        protected long[] createSnapshot() {
            return new long[]{tick, usedIn, usedOut};
        }

        @Override
        protected void revertToSnapshot(long[] s) {
            tick = s[0];
            usedIn = s[1];
            usedOut = s[2];
        }
    };

    private void roll(long gameTime) {
        if (gameTime != tick) {
            tick = gameTime;
            usedIn = 0;
            usedOut = 0;
        }
    }

    /** How much of {@code want} may go in at {@code gameTime} under {@code limit}. */
    public long allowIn(long gameTime, long limit, long want) {
        if (want <= 0 || limit <= 0) return want;
        roll(gameTime);
        return Math.max(0, Math.min(want, limit - usedIn));
    }

    /** How much of {@code want} may come out at {@code gameTime} under {@code limit}. */
    public long allowOut(long gameTime, long limit, long want) {
        if (want <= 0 || limit <= 0) return want;
        roll(gameTime);
        return Math.max(0, Math.min(want, limit - usedOut));
    }

    /** Spend {@code n} of the input budget; with a transaction, a rollback gives it back. */
    public void usedIn(long gameTime, long limit, long n, @Nullable TransactionContext tx) {
        if (n <= 0 || limit <= 0) return;
        if (tx != null) journal.updateSnapshots(tx);
        roll(gameTime);
        usedIn += n;
    }

    /** Spend {@code n} of the output budget; with a transaction, a rollback gives it back. */
    public void usedOut(long gameTime, long limit, long n, @Nullable TransactionContext tx) {
        if (n <= 0 || limit <= 0) return;
        if (tx != null) journal.updateSnapshots(tx);
        roll(gameTime);
        usedOut += n;
    }

    public long usedIn(long gameTime) {
        return gameTime == tick ? usedIn : 0;
    }

    public long usedOut(long gameTime) {
        return gameTime == tick ? usedOut : 0;
    }
}
