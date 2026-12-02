package lostfound.service;

import lostfound.domain.Building;
import lostfound.domain.Category;
import lostfound.domain.ItemColor;
import lostfound.domain.LostAlert;
import lostfound.llm.LlmClient;
import lostfound.matching.MatchResult;
import lostfound.matching.ScoreDetail;
import lostfound.matching.SearchQuery;
import lostfound.parsing.LlmQueryParser;
import lostfound.repository.InMemoryItemRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static lostfound.TestItems.umbrella;
import static org.junit.jupiter.api.Assertions.*;

/** 색상·건물을 여러 개 고를 수 있는 검색 조건 테스트. */
class MultiSelectTest {

    private static ScoreDetail detail(MatchResult r, String rule) {
        return r.details().stream().filter(d -> d.ruleName().equals(rule)).findFirst().orElseThrow();
    }

    private static MatchResult only(LostFoundService service, SearchQuery q) {
        List<MatchResult> results = service.searchRuleOnly(q);
        assertEquals(1, results.size());
        return results.get(0);
    }

    @Test void 색상을_여러_개_고르면_그중_하나만_맞아도_완전_일치다() {
        LostFoundService service = new LostFoundService(new InMemoryItemRepository(
                List.of(umbrella("ITEM-1", ItemColor.WHITE, Building.LIBRARY, 1))), null);
        SearchQuery q = SearchQuery.of(Category.GENERAL, List.of(ItemColor.BLACK, ItemColor.WHITE),
                null, List.of(), null, null, "");
        assertEquals(20, detail(only(service, q), "색상").earned());
    }

    @Test void 건물을_여러_개_고르면_그중_하나만_맞아도_건물_일치다() {
        LostFoundService service = new LostFoundService(new InMemoryItemRepository(
                List.of(umbrella("ITEM-1", ItemColor.BLUE, Building.MAIN_HALL, 2))), null);
        SearchQuery q = SearchQuery.of(Category.GENERAL, List.of(),
                null, List.of(Building.ENGINEERING, Building.MAIN_HALL), null, null, "");
        assertEquals(15, detail(only(service, q), "건물").earned());
    }

    @Test void 고른_건물_어디에도_없으면_0점이다() {
        LostFoundService service = new LostFoundService(new InMemoryItemRepository(
                List.of(umbrella("ITEM-1", ItemColor.BLUE, Building.ORANGE_CAFETERIA, 1))), null);
        SearchQuery q = SearchQuery.of(Category.GENERAL, List.of(),
                null, List.of(Building.WONHWA, Building.HEALTH_MEDICAL), null, null, "");
        assertTrue(detail(only(service, q), "건물").earned() < 15);
    }

    @Test void 오프라인_해석도_색상과_건물을_여러_개_찾는다() {
        LostFoundService service = new LostFoundService(new InMemoryItemRepository(List.of()), null);
        SearchQuery q = service.parseRuleOnly("공학관과 본관 사이에서 검정 흰색 줄무늬 후드티 잃어버렸어요");
        assertEquals(List.of(Building.ENGINEERING, Building.MAIN_HALL), q.buildings());
        assertEquals(List.of(ItemColor.BLACK, ItemColor.WHITE), q.colors());
    }

    @Test void 오렌지식당은_색상으로_잡지_않는다() {
        LostFoundService service = new LostFoundService(new InMemoryItemRepository(List.of()), null);
        SearchQuery q = service.parseRuleOnly("오렌지식당에서 우산 잃어버렸어요");
        assertEquals(List.of(Building.ORANGE_CAFETERIA), q.buildings());
        assertFalse(q.colors().contains(ItemColor.ORANGE));
    }

    @Test void LLM이_배열로_답해도_여러_개를_받는다() {
        LlmClient llm = new LlmClient() {
            @Override public String complete(String systemPrompt, String userInput) {
                return """
                        {"category":"BAG_CLOTHING","colors":["BLACK","WHITE"],"lostDate":null,
                         "buildings":["ENGINEERING","MAIN_HALL"],"floor":null,"detailText":"줄무늬 후드티"}
                        """;
            }
            @Override public boolean isOnline() { return true; }
        };
        SearchQuery q = new LlmQueryParser(llm).parse("공학관과 본관 사이 검정 흰 줄무늬 후드티");
        assertEquals(List.of(ItemColor.BLACK, ItemColor.WHITE), q.colors());
        assertEquals(List.of(Building.ENGINEERING, Building.MAIN_HALL), q.buildings());
    }

    @Test void 알림_요청에도_여러_조건이_그대로_남는다() {
        SearchQuery q = SearchQuery.of(Category.BAG_CLOTHING, List.of(ItemColor.BLACK, ItemColor.WHITE),
                null, List.of(Building.ENGINEERING, Building.MAIN_HALL), null, "후드티", "후드티");
        LostAlert a = LostAlert.fromQuery("ALERT-1", LocalDate.of(2026, 12, 2), q, "");
        assertEquals(q.colors(), a.toQuery().colors());
        assertEquals(q.buildings(), a.toQuery().buildings());
        assertTrue(a.colorLabels().contains("/"));
        assertTrue(a.buildingLabels().contains("/"));
    }

    // ---- 습득물 쪽 여러 색 (등록 화면) ----

    private static lostfound.domain.Item stripedHoodie() {
        lostfound.domain.Item item = umbrella("ITEM-1", ItemColor.BLACK, Building.ENGINEERING, 2);
        item.setMoreColors(List.of(ItemColor.WHITE));
        return item;
    }

    @Test void 여러_색_물건은_어느_색으로_찾아도_색상_만점이다() {
        LostFoundService service = new LostFoundService(new InMemoryItemRepository(List.of(stripedHoodie())), null);
        SearchQuery white = SearchQuery.of(Category.GENERAL, List.of(ItemColor.WHITE), null, List.of(), null, null, "");
        SearchQuery black = SearchQuery.of(Category.GENERAL, List.of(ItemColor.BLACK), null, List.of(), null, null, "");
        assertEquals(20, detail(only(service, white), "색상").earned());
        assertEquals(20, detail(only(service, black), "색상").earned());
    }

    @Test void 물건_색_중_하나와_같은_계열이면_부분_점수다() {
        LostFoundService service = new LostFoundService(new InMemoryItemRepository(List.of(stripedHoodie())), null);
        SearchQuery gray = SearchQuery.of(Category.GENERAL, List.of(ItemColor.GRAY), null, List.of(), null, null, "");
        SearchQuery red = SearchQuery.of(Category.GENERAL, List.of(ItemColor.RED), null, List.of(), null, null, "");
        assertEquals(10, detail(only(service, gray), "색상").earned(), "회색은 검정·흰색과 같은 무채색 계열");
        assertEquals(0, detail(only(service, red), "색상").earned());
    }

    @Test void 추가_색에서_대표_색_모름_중복은_빠진다() {
        lostfound.domain.Item item = umbrella("ITEM-1", ItemColor.BLACK, Building.ENGINEERING, 2);
        item.setMoreColors(List.of(ItemColor.BLACK, ItemColor.UNKNOWN, ItemColor.WHITE, ItemColor.WHITE));
        assertEquals(List.of(ItemColor.WHITE), item.getMoreColors());
        assertEquals(List.of(ItemColor.BLACK, ItemColor.WHITE), item.colors());
        assertEquals("검정/흰색", item.colorLabels());
    }

    @Test void 흰색으로_신청한_알림이_검정_흰색_물건_등록에_맞춰진다() {
        LostFoundService service = new LostFoundService(new InMemoryItemRepository(List.of()), null);
        service.useAlertRepository(new lostfound.repository.InMemoryLostAlertRepository());
        SearchQuery q = new SearchQuery(Category.GENERAL, ItemColor.WHITE, null, Building.ENGINEERING, 2,
                "자동 장우산", "공학관 2층 흰 장우산");
        service.registerAlert(q, "010-0000-0000", true, LocalDate.of(2026, 11, 20));
        assertEquals(1, service.registerItem(stripedHoodie()).size());
    }
}
