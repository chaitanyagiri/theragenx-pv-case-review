package com.theragenx.pvcase.cases;

import com.theragenx.pvcase.cases.model.CaseRecord;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Repository;

/**
 * In-memory store: case id → version history, newest first. All read-modify-write goes
 * through {@link #appendVersion} inside ConcurrentHashMap.compute — per-key mutual
 * exclusion, so concurrent follow-ups cannot lose updates. Values are
 * ConcurrentLinkedDeque so lock-free readers (peekFirst) are safe while a writer runs.
 */
@Repository
public class CaseRepository {

    private final ConcurrentHashMap<String, ConcurrentLinkedDeque<CaseRecord>> store =
            new ConcurrentHashMap<>();

    public Optional<CaseRecord> findCurrent(String caseId) {
        ConcurrentLinkedDeque<CaseRecord> history = store.get(caseId);
        return history == null ? Optional.empty() : Optional.ofNullable(history.peekFirst());
    }

    public List<CaseRecord> findAllCurrent() {
        return store.values().stream()
                .map(ConcurrentLinkedDeque::peekFirst)
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(CaseRecord::caseId))
                .toList();
    }

    /**
     * Atomically compute and append the next version. The updater receives the current
     * version (null if the case doesn't exist) and may throw to abort — the store is
     * left unchanged on throw.
     */
    public CaseRecord appendVersion(String caseId, UnaryOperator<CaseRecord> updater) {
        AtomicReference<CaseRecord> appended = new AtomicReference<>();
        store.compute(caseId, (id, history) -> {
            ConcurrentLinkedDeque<CaseRecord> h =
                    history != null ? history : new ConcurrentLinkedDeque<>();
            CaseRecord next = updater.apply(h.peekFirst());
            h.addFirst(next);
            appended.set(next);
            return h;
        });
        return appended.get();
    }

    /**
     * Replace the whole stored case with a single snapshot version (PUT restore).
     * Resetting history makes restore idempotent: same PUT twice → identical state.
     * A follow-up racing this loses (last-writer-wins) — intended: a restore
     * reinstates the snapshot, full stop.
     */
    public CaseRecord replace(String caseId, CaseRecord snapshot) {
        store.compute(caseId, (id, ignored) -> {
            ConcurrentLinkedDeque<CaseRecord> history = new ConcurrentLinkedDeque<>();
            history.addFirst(snapshot);
            return history;
        });
        return snapshot;
    }
}
