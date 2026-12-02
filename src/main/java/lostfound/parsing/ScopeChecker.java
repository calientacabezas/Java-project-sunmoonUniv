package lostfound.parsing;

import lostfound.domain.Building;
import lostfound.matching.SearchQuery;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 검색 문장이 시스템 범위(선문대 교내 건물·층) 밖을 가리키는지 확인한다.
 * AI나 규칙 파서는 범위 밖 장소·층을 "모름"으로 바꾸므로, 사용자는 왜 모름이 됐는지 알 수 없다.
 * 그래서 원문과 추출 결과를 함께 보고 안내 문구를 만든다. LLM을 쓰지 않으므로 오프라인에서도 같다.
 */
public final class ScopeChecker {

    public enum Kind { OFF_CAMPUS, NO_SUCH_FLOOR }

    public record ScopeWarning(Kind kind, String found, String message) {}

    /** "탕정역", "천안아산역" 등 "OO역" (지역·영역 같은 일반 단어는 제외). */
    private static final Pattern STATION = Pattern.compile("([가-힣A-Za-z0-9]{1,8})역(?=에서|에|앞|근처|쪽|\\s|,|\\.|$)");
    private static final Set<String> NOT_STATION = Set.of("지", "영", "구", "무", "전", "해", "반", "수", "역");

    /** 교내에 없는 장소를 뜻하는 말. 캠퍼스에도 있는 카페·편의점·식당은 넣지 않는다. */
    private static final List<String> OFF_CAMPUS_WORDS = List.of(
            "정류장", "정류소", "터미널", "공항", "지하철", "전철", "버스", "택시", "기차", "KTX", "시내");
    private static final Pattern OFF_CAMPUS_EN = Pattern.compile(
            "\\b(station|bus|subway|taxi|airport|train|downtown)\\b", Pattern.CASE_INSENSITIVE);

    /** "32층", "지하 3층", "3rd floor", "floor 12" */
    private static final Pattern FLOOR_KO = Pattern.compile("(지하\\s*)?(\\d{1,3})\\s*층");
    private static final Pattern FLOOR_EN = Pattern.compile(
            "(\\d{1,3})(?:st|nd|rd|th)?\\s+floor|floor\\s+(\\d{1,3})", Pattern.CASE_INSENSITIVE);

    private ScopeChecker() {}

    public static List<ScopeWarning> check(String maskedText, SearchQuery query) {
        String text = maskedText == null ? "" : maskedText;
        List<Building> buildings = query == null ? List.of() : query.buildings();
        Building building = buildings.isEmpty() ? Building.UNKNOWN : buildings.get(0);
        List<ScopeWarning> warnings = new ArrayList<>();

        // 1) 교내 건물을 못 찾았는데 교외 장소가 보이면 범위 밖
        if (buildings.isEmpty()) {
            String place = findOffCampusPlace(text);
            if (place != null) {
                warnings.add(new ScopeWarning(Kind.OFF_CAMPUS, place,
                        "'" + place + "'은(는) 교내 장소가 아니에요. 이 시스템은 선문대 교내에서 주운 물건만 다룹니다. "
                                + "학교 밖에서 잃어버렸다면 경찰민원24(구 LOST112) 습득물 검색을 이용해 주세요. "
                                + "교내에서 잃어버렸다면 아래에서 건물을 직접 골라 주세요."));
            }
        }

        // 2) 그 건물(또는 교내 어디에도)에 없는 층
        Set<Integer> mentioned = new LinkedHashSet<>(findFloors(text));
        if (query != null && query.floor() != null) mentioned.add(query.floor());
        for (int f : mentioned) {
            if (!isValidFloor(buildings, f)) {
                String floorText = Building.floorText(f);
                String where;
                if (buildings.size() > 1) {
                    where = "말씀하신 건물(" + String.join("·", buildings.stream().map(Building::label).toList())
                            + ") 어디에도 없어서";
                } else if (building.hasVerifiedFloors() && building.lowestFloor() == building.topFloor()) {
                    where = building.label() + "은(는) 단층 건물이라";
                } else if (building.hasVerifiedFloors()) {
                    where = building.label() + "은(는) " + building.floorRangeText() + "까지라";
                } else {
                    where = "교내 건물은 " + building.floorRangeText() + " 범위라";
                }
                warnings.add(new ScopeWarning(Kind.NO_SUCH_FLOOR, floorText,
                        "'" + floorText + "'은(는) 없는 층이에요. " + where
                                + " 층은 '모름'으로 두었어요. 맞는 층이 있으면 아래에서 골라 주세요."));
                break;   // 같은 안내를 여러 번 띄우지 않음
            }
        }
        return warnings;
    }

    /** 경고가 있으면 검색 조건의 층을 "모름"으로 바꿀지 판단할 때 쓴다. */
    public static boolean isValidFloor(Building building, Integer floor) {
        return floor == null || (building == null ? Building.UNKNOWN : building).hasFloor(floor);
    }

    /** 여러 건물 중 하나라도 그 층이 있으면 유효 (건물이 없으면 교내 전체 범위로 판단). */
    public static boolean isValidFloor(List<Building> buildings, Integer floor) {
        if (floor == null) return true;
        if (buildings == null || buildings.isEmpty()) return Building.UNKNOWN.hasFloor(floor);
        return buildings.stream().anyMatch(b -> b.hasFloor(floor));
    }

    static String findOffCampusPlace(String text) {
        Matcher m = STATION.matcher(text);
        while (m.find()) {
            if (!NOT_STATION.contains(m.group(1))) return m.group(1) + "역";
        }
        for (String w : OFF_CAMPUS_WORDS) {
            if (text.contains(w)) return w;
        }
        Matcher en = OFF_CAMPUS_EN.matcher(text);
        if (en.find()) return en.group(1).toLowerCase(Locale.ROOT);
        return null;
    }

    static List<Integer> findFloors(String text) {
        List<Integer> floors = new ArrayList<>();
        Matcher ko = FLOOR_KO.matcher(text);
        while (ko.find()) {
            int f = Integer.parseInt(ko.group(2));
            floors.add(ko.group(1) != null ? -f : f);
        }
        Matcher en = FLOOR_EN.matcher(text);
        while (en.find()) {
            floors.add(Integer.parseInt(en.group(1) != null ? en.group(1) : en.group(2)));
        }
        return floors;
    }
}
