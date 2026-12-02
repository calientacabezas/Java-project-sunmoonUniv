package lostfound.repository;

import lostfound.domain.LostAlert;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 메모리 저장 (테스트·실험용, 종료하면 사라짐). */
public class InMemoryLostAlertRepository implements LostAlertRepository {
    private final Map<String, LostAlert> alerts = new LinkedHashMap<>();

    @Override public synchronized void save(LostAlert alert) { alerts.put(alert.getId(), alert); }
    @Override public synchronized List<LostAlert> findAll() { return new ArrayList<>(alerts.values()); }
    @Override public synchronized Optional<LostAlert> findById(String id) { return Optional.ofNullable(alerts.get(id)); }
    @Override public synchronized void delete(String id) { alerts.remove(id); }
}
