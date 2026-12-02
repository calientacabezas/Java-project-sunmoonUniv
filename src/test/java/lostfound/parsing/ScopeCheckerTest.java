package lostfound.parsing;

import lostfound.domain.Building;
import lostfound.domain.Category;
import lostfound.domain.ItemColor;
import lostfound.matching.SearchQuery;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ScopeCheckerTest {

    private static SearchQuery q(Building b, Integer floor) {
        return new SearchQuery(Category.ELECTRONICS, ItemColor.UNKNOWN, null, b, floor, "노트북 충전기", "");
    }

    @Test void 교외_역은_범위_밖으로_안내한다() {
        List<ScopeChecker.ScopeWarning> w = ScopeChecker.check(
                "어제 탕정역에서 노트북 충전기 잃어버렸어요", q(Building.UNKNOWN, null));
        assertEquals(1, w.size());
        assertEquals(ScopeChecker.Kind.OFF_CAMPUS, w.get(0).kind());
        assertEquals("탕정역", w.get(0).found());
        assertTrue(w.get(0).message().contains("경찰민원24"));
    }

    @Test void 버스와_영어_장소도_찾는다() {
        assertEquals("버스", ScopeChecker.check("버스에 지갑 두고 내렸어요", q(Building.UNKNOWN, null)).get(0).found());
        assertEquals("station", ScopeChecker.check("I lost my wallet at the station", q(Building.UNKNOWN, null)).get(0).found());
    }

    @Test void 지역_같은_일반_단어는_역으로_보지_않는다() {
        assertTrue(ScopeChecker.check("이 지역 근처에서 잃어버린 것 같아요", q(Building.UNKNOWN, null)).isEmpty());
    }

    @Test void 교내_건물을_찾았으면_교외_단어가_있어도_안내하지_않는다() {
        assertTrue(ScopeChecker.check("학생회관 앞 버스 정류장에서 잃어버렸어요", q(Building.STUDENT_HALL, null)).isEmpty());
    }

    @Test void 없는_층은_안내한다() {
        List<ScopeChecker.ScopeWarning> w = ScopeChecker.check(
                "어제 공학관에 32층에서 노트북 충전기 잃어버렸어요", q(Building.ENGINEERING, null));
        assertEquals(1, w.size());
        assertEquals(ScopeChecker.Kind.NO_SUCH_FLOOR, w.get(0).kind());
        assertEquals("32층", w.get(0).found());
        assertTrue(w.get(0).message().contains("공학관"));
    }

    @Test void AI가_뽑은_층이_범위_밖이어도_안내한다() {
        assertFalse(ScopeChecker.check("공학관 서른두 번째 층", q(Building.ENGINEERING, 32)).isEmpty());
        assertFalse(ScopeChecker.isValidFloor(Building.ENGINEERING, 32));
    }

    @Test void 있는_층과_지하_1층은_안내하지_않는다() {
        assertTrue(ScopeChecker.check("공학관 3층에서 잃어버렸어요", q(Building.ENGINEERING, 3)).isEmpty());
        assertTrue(ScopeChecker.check("도서관 지하 1층", q(Building.LIBRARY, -1)).isEmpty());
        assertFalse(ScopeChecker.check("도서관 지하 3층", q(Building.LIBRARY, null)).isEmpty());
        assertTrue(ScopeChecker.check("library 2nd floor", q(Building.LIBRARY, 2)).isEmpty());
    }

    @Test void 확인된_건물_층_범위를_따른다() {
        assertTrue(Building.MAIN_HALL.hasFloor(12));
        assertTrue(Building.MAIN_HALL.hasFloor(-1));
        assertFalse(Building.ENGINEERING.hasFloor(-1), "공학관은 1층부터");
        assertFalse(Building.STUDENT_HALL.hasFloor(5), "학생회관은 4층까지");
        assertTrue(Building.DORMITORY.hasFloor(14));
        assertFalse(Building.DORMITORY.hasFloor(15));
        assertTrue(Building.LIBRARY.hasFloor(5));
        assertFalse(Building.LIBRARY.hasFloor(6), "도서관은 5층까지");
        assertTrue(Building.SPORTS_SCIENCE.hasFloor(-1), "스포츠과학관은 지하 1층부터");
        assertFalse(Building.SPORTS_SCIENCE.hasFloor(5), "스포츠과학관은 4층까지");
        assertTrue(Building.GYMNASIUM.hasFloor(3));
        assertFalse(Building.GYMNASIUM.hasFloor(4), "체육관은 3층까지");
        assertTrue(Building.UNKNOWN.hasFloor(-2), "건물 모름이면 교내 전체 범위");
        assertTrue(Building.UNKNOWN.hasFloor(14));
        assertFalse(Building.UNKNOWN.hasFloor(15));
        assertTrue(Building.WONHWA.hasFloor(7));
        assertFalse(Building.WONHWA.hasFloor(8), "원화관은 7층까지");
        assertFalse(Building.WONHWA.hasFloor(-1), "원화관은 1층부터");
        assertFalse(Building.HEALTH_MEDICAL.hasFloor(6), "보건의료관은 5층까지");
        assertTrue(Building.NATURAL_SCIENCE.hasFloor(-1));
        assertTrue(Building.NATURAL_SCIENCE.hasFloor(-2), "자연관은 지하 2층부터");
        assertFalse(Building.LIBRARY.hasFloor(-2), "도서관은 지하 1층까지");
        assertEquals(List.of(-2, -1, 1, 2, 3, 4, 5), Building.NATURAL_SCIENCE.floorOptions());
        assertTrue(ScopeChecker.check("자연관 지하 2층 실험실", q(Building.NATURAL_SCIENCE, -2)).isEmpty());
        assertEquals(List.of(1), Building.ORANGE_CAFETERIA.floorOptions());
        assertEquals("단층(1층)", Building.ORANGE_CAFETERIA.floorRangeText());
    }

    @Test void 공학관_지하는_범위_밖으로_안내하고_범위를_알려준다() {
        List<ScopeChecker.ScopeWarning> w = ScopeChecker.check("공학관 지하 1층에서 잃어버렸어요", q(Building.ENGINEERING, -1));
        assertEquals(1, w.size());
        assertTrue(w.get(0).message().contains("공학관은(는) 1층~7층"), w.get(0).message());
    }

    @Test void 기숙사_10층_이상도_정상() {
        assertTrue(ScopeChecker.check("104동 12층 복도에서 잃어버렸어요", q(Building.DORMITORY, 12)).isEmpty());
    }

    @Test void 층_목록은_건물에_맞게_만든다() {
        assertEquals(List.of(-1, 1, 2, 3, 4, 5), Building.HUMANITIES.floorOptions());
        assertEquals(7, Building.ENGINEERING.floorOptions().size());
        assertEquals("지하 1층~12층", Building.MAIN_HALL.floorRangeText());
    }

    @Test void 단층_건물은_단층이라고_안내한다() {
        List<ScopeChecker.ScopeWarning> w = ScopeChecker.check("오렌지식당 2층에서 잃어버렸어요", q(Building.ORANGE_CAFETERIA, 2));
        assertEquals(1, w.size());
        assertTrue(w.get(0).message().contains("단층 건물"), w.get(0).message());
    }
}
