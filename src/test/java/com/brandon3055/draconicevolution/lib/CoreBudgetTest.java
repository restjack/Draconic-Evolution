package com.brandon3055.draconicevolution.lib;

import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Core Monitor budget (audit finding 4): a simulated or aborted transfer must not
 * eat the tick's limit, and transfers inside one transaction must share it.
 */
public class CoreBudgetTest {
    private static final long TICK = 100;
    private static final long LIMIT = 1000;

    /** What a pylon does: ask how much is allowed, move it, spend it in the transaction. */
    private static long moveIn(CoreBudget budget, long want, Transaction tx) {
        long moved = budget.allowIn(TICK, LIMIT, want);
        budget.usedIn(TICK, LIMIT, moved, tx);
        return moved;
    }

    private static long moveOut(CoreBudget budget, long want, Transaction tx) {
        long moved = budget.allowOut(TICK, LIMIT, want);
        budget.usedOut(TICK, LIMIT, moved, tx);
        return moved;
    }

    @Test
    public void abortRestoresBudget() {
        CoreBudget budget = new CoreBudget();
        try (Transaction tx = Transaction.openRoot()) {
            assertEquals(600, moveIn(budget, 600, tx));
            assertEquals(400, moveOut(budget, 400, tx));
            // no commit: a simulation
        }
        assertEquals(0, budget.usedIn(TICK));
        assertEquals(0, budget.usedOut(TICK));
        assertEquals(LIMIT, budget.allowIn(TICK, LIMIT, Long.MAX_VALUE));
        assertEquals(LIMIT, budget.allowOut(TICK, LIMIT, Long.MAX_VALUE));
    }

    @Test
    public void simulationThenRealTransferGetsFullLimit() {
        CoreBudget budget = new CoreBudget();
        try (Transaction sim = Transaction.openRoot()) {
            assertEquals(LIMIT, moveIn(budget, 5000, sim));
        }
        try (Transaction real = Transaction.openRoot()) {
            assertEquals(LIMIT, moveIn(budget, 5000, real));
            real.commit();
        }
        assertEquals(LIMIT, budget.usedIn(TICK));
    }

    @Test
    public void commitKeepsBudget() {
        CoreBudget budget = new CoreBudget();
        try (Transaction tx = Transaction.openRoot()) {
            assertEquals(700, moveIn(budget, 700, tx));
            tx.commit();
        }
        assertEquals(700, budget.usedIn(TICK));
        assertEquals(300, budget.allowIn(TICK, LIMIT, Long.MAX_VALUE));
    }

    @Test
    public void abortedNestedKeepsOuterSpend() {
        CoreBudget budget = new CoreBudget();
        try (Transaction outer = Transaction.openRoot()) {
            assertEquals(300, moveIn(budget, 300, outer));
            try (Transaction inner = Transaction.open(outer)) {
                assertEquals(500, moveIn(budget, 500, inner));
            }
            assertEquals(300, budget.usedIn(TICK));
            outer.commit();
        }
        assertEquals(300, budget.usedIn(TICK));
    }

    @Test
    public void twoTransfersInOneTransactionCannotExceedLimit() {
        CoreBudget budget = new CoreBudget();
        try (Transaction tx = Transaction.openRoot()) {
            long a = moveIn(budget, 800, tx); // pylon 1
            long b = moveIn(budget, 800, tx); // pylon 2, same core
            assertEquals(800, a);
            assertEquals(200, b);
            tx.commit();
        }
        assertEquals(LIMIT, budget.usedIn(TICK));
        assertEquals(0, budget.allowIn(TICK, LIMIT, 1));
    }

    @Test
    public void newTickResetsBudget() {
        CoreBudget budget = new CoreBudget();
        budget.usedOut(TICK, LIMIT, LIMIT, null);
        assertEquals(0, budget.allowOut(TICK, LIMIT, 10));
        assertEquals(10, budget.allowOut(TICK + 1, LIMIT, 10));
    }

    @Test
    public void abortAcrossTickRestoresOldTick() {
        CoreBudget budget = new CoreBudget();
        budget.usedIn(TICK, LIMIT, 900, null);
        try (Transaction tx = Transaction.openRoot()) {
            budget.usedIn(TICK + 1, LIMIT, 50, tx);
        }
        assertEquals(900, budget.usedIn(TICK));
        assertEquals(LIMIT, budget.allowIn(TICK + 1, LIMIT, Long.MAX_VALUE));
    }

    @Test
    public void noLimitSpendsNothing() {
        CoreBudget budget = new CoreBudget();
        assertEquals(5000, budget.allowIn(TICK, 0, 5000));
        budget.usedIn(TICK, 0, 5000, null);
        assertEquals(0, budget.usedIn(TICK));
    }
}
