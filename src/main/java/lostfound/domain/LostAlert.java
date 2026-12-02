package lostfound.domain;

import lostfound.matching.SearchQuery;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 분실 알림 신청 1건 (계획서 F9 "분실 신고·자동 재매칭"의 관리자 알림 방식 구현).
 * 찾는 사람이 검색 결과에서 자기 물건을 찾지 못했을 때, 정리된 검색 조건과 연락처를 남긴다.
 * 이후 습득물이 등록되면 같은 점수 규칙으로 비교해, 맞으면 관리자에게 알린다.
 *
 * 개인정보: 연락처는 LLM으로 보내지 않고 관리자 권한 탭에서만 보이며,
 * 연락 완료 처리하거나 신청 후 30일이 지나면 신청 자체를 지운다.
 */
public class LostAlert {

    private final String id;
    private final LocalDate createdAt;
    private final Category category;
    private final ItemColor color;
    private final LocalDate lostDate;     // 모르면 null
    private final Building building;
    private final Integer floor;          // 모르면 null
    private final String detailText;      // 마스킹된 세부 설명·키워드
    private final String contact;
    private final List<ItemColor> moreColors;      // 여러 색을 말한 경우 대표 색 외의 색
    private final List<Building> moreBuildings;    // 여러 곳을 말한 경우 대표 건물 외의 건물
    private AlertStatus status;
    private String matchedItemId;         // 마지막으로 맞은 습득물 (없으면 null)
    private int matchedScore;

    public LostAlert(String id, LocalDate createdAt, Category category, ItemColor color, LocalDate lostDate,
                     Building building, Integer floor, String detailText, String contact,
                     AlertStatus status, String matchedItemId, int matchedScore) {
        this(id, createdAt, category, color, lostDate, building, floor, detailText, contact,
                status, matchedItemId, matchedScore, List.of(), List.of());
    }

    public LostAlert(String id, LocalDate createdAt, Category category, ItemColor color, LocalDate lostDate,
                     Building building, Integer floor, String detailText, String contact,
                     AlertStatus status, String matchedItemId, int matchedScore,
                     List<ItemColor> moreColors, List<Building> moreBuildings) {
        this.moreColors = moreColors == null ? List.of() : List.copyOf(moreColors);
        this.moreBuildings = moreBuildings == null ? List.of() : List.copyOf(moreBuildings);
        this.id = id;
        this.createdAt = createdAt;
        this.category = category == null ? Category.UNKNOWN : category;
        this.color = color == null ? ItemColor.UNKNOWN : color;
        this.lostDate = lostDate;
        this.building = building == null ? Building.UNKNOWN : building;
        this.floor = (floor == null || floor == 0) ? null : floor;
        this.detailText = detailText == null ? "" : detailText;
        this.contact = contact;
        this.status = status == null ? AlertStatus.WAITING : status;
        this.matchedItemId = (matchedItemId == null || matchedItemId.isBlank()) ? null : matchedItemId;
        this.matchedScore = matchedScore;
    }

    /** 검색 조건으로 새 신청을 만든다 (상태: 대기 중). */
    public static LostAlert fromQuery(String id, LocalDate createdAt, SearchQuery q, String contact) {
        return new LostAlert(id, createdAt, q.category(), q.color(), q.lostDate(), q.building(), q.floor(),
                q.detailText(), contact, AlertStatus.WAITING, null, 0, q.moreColors(), q.moreBuildings());
    }

    /** 점수 규칙에 넣을 검색 조건. */
    public SearchQuery toQuery() {
        return new SearchQuery(category, color, lostDate, building, floor, detailText, detailText,
                moreColors, moreBuildings);
    }

    public void markMatched(String itemId, int score) {
        this.status = AlertStatus.MATCHED;
        this.matchedItemId = itemId;
        this.matchedScore = score;
    }

    /** 관리자 목록에 보여 줄 조건 요약 ("모름"인 항목은 뺀다). */
    public String conditionSummary() {
        StringBuilder sb = new StringBuilder();
        if (category != Category.UNKNOWN) sb.append(category.label());
        if (!toQuery().colors().isEmpty()) append(sb, colorLabels());
        if (!toQuery().buildings().isEmpty()) append(sb, buildingLabels() + (floor == null ? "" : " " + floorText(floor)));
        if (lostDate != null) append(sb, lostDate + " 분실");
        if (!detailText.isBlank()) append(sb, "\"" + detailText + "\"");
        return sb.length() == 0 ? "(조건 없음)" : sb.toString();
    }

    private static void append(StringBuilder sb, String s) {
        if (sb.length() > 0) sb.append(" · ");
        sb.append(s);
    }

    private static String floorText(int floor) {
        return floor < 0 ? "지하 " + (-floor) + "층" : floor + "층";
    }

    /** "검정/흰색"처럼 말한 색을 모두 (모름이면 "모름"). */
    public String colorLabels() {
        List<String> names = new ArrayList<>();
        for (ItemColor c : toQuery().colors()) names.add(c.label());
        return names.isEmpty() ? ItemColor.UNKNOWN.label() : String.join("/", names);
    }

    /** "공학관/본관"처럼 말한 건물을 모두 (모름이면 "모름"). */
    public String buildingLabels() {
        List<String> names = new ArrayList<>();
        for (Building b : toQuery().buildings()) names.add(b.label());
        return names.isEmpty() ? Building.UNKNOWN.label() : String.join("/", names);
    }

    public List<ItemColor> getMoreColors() { return moreColors; }
    public List<Building> getMoreBuildings() { return moreBuildings; }

    public String getId() { return id; }
    public LocalDate getCreatedAt() { return createdAt; }
    public Category getCategory() { return category; }
    public ItemColor getColor() { return color; }
    public LocalDate getLostDate() { return lostDate; }
    public Building getBuilding() { return building; }
    public Integer getFloor() { return floor; }
    public String getDetailText() { return detailText; }
    public String getContact() { return contact; }
    public AlertStatus getStatus() { return status; }
    public String getMatchedItemId() { return matchedItemId; }
    public int getMatchedScore() { return matchedScore; }
}
