package com.theragenx.pvcase.queries;

import com.theragenx.pvcase.queries.model.ReviewQuery;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Repository;

@Repository
public class QueryRepository {

    private static final String ID_PREFIX = "Q-";

    private final ConcurrentHashMap<String, ConcurrentLinkedQueue<ReviewQuery>> byCase =
            new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();

    public String nextId() {
        return ID_PREFIX + "%04d".formatted(sequence.incrementAndGet());
    }

    public ReviewQuery append(ReviewQuery query) {
        byCase.computeIfAbsent(query.caseId(), id -> new ConcurrentLinkedQueue<>()).add(query);
        return query;
    }

    public List<ReviewQuery> findByCase(String caseId) {
        ConcurrentLinkedQueue<ReviewQuery> queries = byCase.get(caseId);
        return queries == null ? List.of() : List.copyOf(queries);
    }
}
