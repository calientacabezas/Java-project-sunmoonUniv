package lostfound.matching;

import lostfound.domain.Building;
import lostfound.domain.Category;
import lostfound.domain.ItemColor;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 정형화된 검색 조건. null 또는 UNKNOWN = "모름". rawText는 마스킹된 원문.
 * <p>
 * 색상과 건물은 여러 개일 수 있다 ("검정·흰색 줄무늬 후드티", "공학관과 본관 사이").
 * color·building은 대표값(첫 번째)이고, 나머지는 moreColors·moreBuildings에 둔다.
 * 점수 규칙은 이 중 물건과 가장 잘 맞는 값으로 채점한다.
 */
public record SearchQuery(Category category, ItemColor color, LocalDate lostDate,
                          Building building, Integer floor, String detailText,
                          String rawText, List<ItemColor> moreColors, List<Building> moreBuildings) {

    public SearchQuery {
        moreColors = moreColors == null ? List.of() : List.copyOf(moreColors);
        moreBuildings = moreBuildings == null ? List.of() : List.copyOf(moreBuildings);
    }

    /** 색상·건물이 하나뿐인 조건 (기존 코드와 실험 코드가 쓰는 형태). */
    public SearchQuery(Category category, ItemColor color, LocalDate lostDate,
                       Building building, Integer floor, String detailText, String rawText) {
        this(category, color, lostDate, building, floor, detailText, rawText, List.of(), List.of());
    }

    /** 고른 색상 목록으로 만든다. 첫 번째가 대표 색상. */
    public static SearchQuery of(Category category, List<ItemColor> colors, LocalDate lostDate,
                                 List<Building> buildings, Integer floor, String detailText, String rawText) {
        List<ItemColor> c = known(colors, ItemColor.UNKNOWN);
        List<Building> b = known(buildings, Building.UNKNOWN);
        return new SearchQuery(category, c.isEmpty() ? ItemColor.UNKNOWN : c.get(0), lostDate,
                b.isEmpty() ? Building.UNKNOWN : b.get(0), floor, detailText, rawText,
                c.size() > 1 ? c.subList(1, c.size()) : List.of(), b.size() > 1 ? b.subList(1, b.size()) : List.of());
    }

    /** "모름"을 뺀 모든 색상 (대표 색상이 먼저). 없으면 빈 목록. */
    public List<ItemColor> colors() {
        List<ItemColor> all = new ArrayList<>();
        all.add(color);
        all.addAll(moreColors);
        return known(all, ItemColor.UNKNOWN);
    }

    /** "모름"을 뺀 모든 건물 (대표 건물이 먼저). 없으면 빈 목록. */
    public List<Building> buildings() {
        List<Building> all = new ArrayList<>();
        all.add(building);
        all.addAll(moreBuildings);
        return known(all, Building.UNKNOWN);
    }

    /** 날짜만 뺀 같은 조건 (실험·알림 매칭용). */
    public SearchQuery withoutDate() {
        return new SearchQuery(category, color, null, building, floor, detailText, rawText, moreColors, moreBuildings);
    }

    /** 세부 설명과 원문만 바꾼 같은 조건 (개인정보를 다시 가릴 때). */
    public SearchQuery withText(String detail, String raw) {
        return new SearchQuery(category, color, lostDate, building, floor, detail, raw, moreColors, moreBuildings);
    }

    private static <E> List<E> known(List<E> values, E unknown) {
        List<E> out = new ArrayList<>();
        if (values == null) return out;
        for (E v : values) {
            if (v != null && v != unknown && !out.contains(v)) out.add(v);
        }
        return out;
    }
}
