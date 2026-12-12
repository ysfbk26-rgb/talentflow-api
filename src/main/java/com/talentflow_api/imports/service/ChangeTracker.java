package com.talentflow_api.imports.service;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Applies values to an entity and remembers whether anything actually changed, which lets every importer report
 * an unchanged re-import as a duplicate instead of rewriting rows.
 */
public final class ChangeTracker {

    private boolean changed;

    public <T> void set(Supplier<T> getter, Consumer<T> setter, T value) {
        T current = getter.get();
        if (!same(current, value)) {
            setter.accept(value);
            changed = true;
        }
    }

    public void markChanged() {
        changed = true;
    }

    public boolean changed() {
        return changed;
    }

    static boolean same(Object left, Object right) {
        if (left instanceof BigDecimal l && right instanceof BigDecimal r) {
            return l.compareTo(r) == 0;
        }
        return Objects.equals(left, right);
    }
}
