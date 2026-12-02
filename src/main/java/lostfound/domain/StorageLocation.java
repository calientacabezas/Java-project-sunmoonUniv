package lostfound.domain;

/** 교내 습득물 보관 장소 3곳. */
public enum StorageLocation {
    MAIN_HALL_116("본관 1층 116호"),
    LIBRARY_DESK("중앙도서관 1층 안내·대출 데스크"),
    DORMITORY_OFFICE("기숙사 4층 행정실 / 사감실");

    private final String label;

    StorageLocation(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** enum 상수명 또는 한글 라벨 문자열로 변환 (값이 없거나 불일치하면 기본 보관처 반환). */
    public static StorageLocation fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return MAIN_HALL_116;
        }
        String trimmed = raw.trim();
        for (StorageLocation loc : values()) {
            if (loc.name().equalsIgnoreCase(trimmed) || loc.label.equals(trimmed)) {
                return loc;
            }
        }
        return MAIN_HALL_116;
    }

    @Override
    public String toString() {
        return label;
    }
}