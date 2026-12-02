package lostfound.domain;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 선문대학교 교내 건물·주요 위치 코드 및 인접 관계.
 * 건물 점수 규칙에서 같은 건물·인접 건물 판단에 사용한다.
 */
public enum Building {
    ENGINEERING("공학관"),
    LIBRARY("도서관"),
    STUDENT_HALL("학생회관"),
    MAIN_HALL("본관"),
    HUMANITIES("인문관"),
    NATURAL_SCIENCE("자연관"),
    WONHWA("원화관"),
    SPORTS_SCIENCE("스포츠과학관"),
    GYMNASIUM("체육관"),
    INDUSTRY_ACADEMY("산학협력관"),
    ORANGE_CAFETERIA("오렌지식당"),
    DORMITORY("기숙사"),
    HEALTH_MEDICAL("보건의료관(평생교육원)"),
    SHUTTLE_BUS_STOP("셔틀버스정류장"),
    EAST_GATE("동문"),
    WEST_GATE("서문"),
    UNKNOWN("모름");

    private static final Map<Building, Set<Building>> ADJACENT_MAP = Map.ofEntries(
            Map.entry(ENGINEERING, EnumSet.of(INDUSTRY_ACADEMY, NATURAL_SCIENCE, LIBRARY, SHUTTLE_BUS_STOP, WEST_GATE)),
            Map.entry(INDUSTRY_ACADEMY, EnumSet.of(ENGINEERING, NATURAL_SCIENCE, SHUTTLE_BUS_STOP)),
            Map.entry(NATURAL_SCIENCE, EnumSet.of(ENGINEERING, INDUSTRY_ACADEMY, LIBRARY, MAIN_HALL)),
            Map.entry(LIBRARY, EnumSet.of(ENGINEERING, NATURAL_SCIENCE, MAIN_HALL, WONHWA)),
            Map.entry(MAIN_HALL, EnumSet.of(LIBRARY, NATURAL_SCIENCE, WONHWA, HUMANITIES)),
            Map.entry(WONHWA, EnumSet.of(MAIN_HALL, LIBRARY, HUMANITIES, STUDENT_HALL)),
            Map.entry(HUMANITIES, EnumSet.of(MAIN_HALL, WONHWA, HEALTH_MEDICAL)),
            Map.entry(STUDENT_HALL, EnumSet.of(WONHWA, ORANGE_CAFETERIA, GYMNASIUM, SPORTS_SCIENCE, EAST_GATE)),
            Map.entry(ORANGE_CAFETERIA, EnumSet.of(STUDENT_HALL, DORMITORY, GYMNASIUM)),
            Map.entry(SPORTS_SCIENCE, EnumSet.of(STUDENT_HALL, GYMNASIUM, SHUTTLE_BUS_STOP, WEST_GATE)),
            Map.entry(GYMNASIUM, EnumSet.of(STUDENT_HALL, SPORTS_SCIENCE, ORANGE_CAFETERIA)),
            Map.entry(DORMITORY, EnumSet.of(ORANGE_CAFETERIA, HEALTH_MEDICAL)),
            Map.entry(HEALTH_MEDICAL, EnumSet.of(HUMANITIES, DORMITORY, EAST_GATE)),
            Map.entry(SHUTTLE_BUS_STOP, EnumSet.of(WEST_GATE, ENGINEERING, SPORTS_SCIENCE, INDUSTRY_ACADEMY)),
            Map.entry(EAST_GATE, EnumSet.of(HEALTH_MEDICAL, STUDENT_HALL)),
            Map.entry(WEST_GATE, EnumSet.of(SHUTTLE_BUS_STOP, SPORTS_SCIENCE, ENGINEERING))
    );

    private final String label;

    Building(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /**
     * 건물을 "모름"으로 골랐을 때 쓰는 교내 전체 범위 (지하 2층 ~ 14층).
     * 가장 낮은 곳은 자연관 지하 2층, 가장 높은 곳은 기숙사 104동 14층이다.
     */
    public static final int MIN_FLOOR = -2;
    public static final int MAX_FLOOR = 14;

    /**
     * 확인된 건물별 층 범위 {가장 낮은 층, 가장 높은 층} (지하 1층 = -1). 출처는 docs/DATA_TABLES.md.
     * 교내 건물 13곳 + 주요 위치 3곳(지상 1층).
     */
    private static final Map<Building, int[]> FLOOR_RANGE = Map.ofEntries(
            Map.entry(MAIN_HALL, new int[]{-1, 12}),
            Map.entry(HUMANITIES, new int[]{-1, 5}),
            Map.entry(NATURAL_SCIENCE, new int[]{-2, 5}),   // 지하 2층부터
            Map.entry(LIBRARY, new int[]{-1, 5}),
            Map.entry(STUDENT_HALL, new int[]{-1, 4}),
            Map.entry(ENGINEERING, new int[]{1, 7}),
            Map.entry(WONHWA, new int[]{1, 7}),
            Map.entry(HEALTH_MEDICAL, new int[]{1, 5}),
            Map.entry(SPORTS_SCIENCE, new int[]{-1, 4}),
            Map.entry(INDUSTRY_ACADEMY, new int[]{1, 4}),
            Map.entry(GYMNASIUM, new int[]{1, 3}),
            Map.entry(ORANGE_CAFETERIA, new int[]{1, 1}),   // 단층 건물
            Map.entry(DORMITORY, new int[]{1, 14}),         // 성화학숙 101~108동 중 가장 높은 104동이 14층
            Map.entry(SHUTTLE_BUS_STOP, new int[]{1, 1}),
            Map.entry(EAST_GATE, new int[]{1, 1}),
            Map.entry(WEST_GATE, new int[]{1, 1})
    );

    /** 이 건물의 가장 낮은 층 (지하 1층이면 -1). */
    public int lowestFloor() {
        return FLOOR_RANGE.containsKey(this) ? FLOOR_RANGE.get(this)[0] : MIN_FLOOR;
    }

    /** 이 건물의 가장 높은 층. 확인 전 건물이면 교내 공통 최고층. */
    public int topFloor() {
        return FLOOR_RANGE.containsKey(this) ? FLOOR_RANGE.get(this)[1] : MAX_FLOOR;
    }

    /** 층수가 확인된 건물인지 (안내 문구를 고를 때 쓴다). */
    public boolean hasVerifiedFloors() {
        return FLOOR_RANGE.containsKey(this);
    }

    /** 이 건물에 있는 층인지 (0은 "모름"이라 따로 처리). */
    public boolean hasFloor(int floor) {
        return floor != 0 && floor >= lowestFloor() && floor <= topFloor();
    }

    /** 층 선택 목록: 지하 1층(있으면), 1층, 2층 … 최고층 순. */
    public List<Integer> floorOptions() {
        List<Integer> floors = new ArrayList<>();
        for (int f = lowestFloor(); f <= topFloor(); f++) {
            if (f != 0) floors.add(f);
        }
        return floors;
    }

    /** 여러 건물을 골랐을 때의 층 목록: 가장 낮은 층 ~ 가장 높은 층. 비어 있으면 교내 전체 범위. */
    public static List<Integer> floorOptionsFor(List<Building> buildings) {
        if (buildings == null || buildings.isEmpty()) return UNKNOWN.floorOptions();
        int low = Integer.MAX_VALUE;
        int high = Integer.MIN_VALUE;
        for (Building b : buildings) {
            low = Math.min(low, b.lowestFloor());
            high = Math.max(high, b.topFloor());
        }
        List<Integer> floors = new ArrayList<>();
        for (int f = low; f <= high; f++) {
            if (f != 0) floors.add(f);
        }
        return floors;
    }

    /** "지하 1층~5층", "1층~7층" 같은 범위 표시. */
    public String floorRangeText() {
        if (lowestFloor() == topFloor()) return "단층(" + floorText(topFloor()) + ")";
        return floorText(lowestFloor()) + "~" + topFloor() + "층";
    }

    public static String floorText(int floor) {
        return floor < 0 ? "지하 " + (-floor) + "층" : floor + "층";
    }

    /** 두 건물이 서로 인접한 건물인지 판별 (동일 건물·UNKNOWN은 false). */
    public boolean isAdjacent(Building other) {
        if (other == null || this == UNKNOWN || other == UNKNOWN || this == other) {
            return false;
        }
        return ADJACENT_MAP.getOrDefault(this, EnumSet.noneOf(Building.class)).contains(other);
    }
}