package lostfound.repository;

import lostfound.domain.LostAlert;

import java.util.List;
import java.util.Optional;

/** 분실 알림 신청 저장소. 습득물 저장소와 같은 방식(MySQL 또는 텍스트 파일)으로 저장한다. */
public interface LostAlertRepository {
    void save(LostAlert alert);
    List<LostAlert> findAll();
    Optional<LostAlert> findById(String id);
    void delete(String id);
}
