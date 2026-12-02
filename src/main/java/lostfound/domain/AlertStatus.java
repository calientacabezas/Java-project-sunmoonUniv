package lostfound.domain;

/** 분실 알림 신청의 상태. */
public enum AlertStatus {
    WAITING("대기 중"),
    MATCHED("맞는 물건 등록됨");

    private final String label;

    AlertStatus(String label) { this.label = label; }

    public String label() { return label; }
}
