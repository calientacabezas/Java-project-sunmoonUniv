package lostfound.service;

import lostfound.domain.AlertStatus;
import lostfound.domain.Building;
import lostfound.domain.Category;
import lostfound.domain.ItemColor;
import lostfound.domain.LostAlert;
import lostfound.exception.LostFoundException;
import lostfound.matching.MatchResult;
import lostfound.matching.SearchQuery;
import lostfound.repository.InMemoryItemRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static lostfound.TestItems.buds;
import static lostfound.TestItems.umbrella;
import static lostfound.TestItems.wallet;
import static org.junit.jupiter.api.Assertions.*;

class LostAlertServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

    private static LostFoundService emptyService() {
        return new LostFoundService(new InMemoryItemRepository(List.of()), null);
    }

    private static SearchQuery budsQuery(LocalDate lostDate) {
        return new SearchQuery(Category.ELECTRONICS, ItemColor.WHITE, lostDate, Building.ENGINEERING, 3,
                "하얀 버즈", "공대 3층에서 하얀 버즈 잃어버렸어요");
    }

    @Test void 결과가_없거나_1위가_기준_미만이면_경고한다() {
        assertTrue(LostFoundService.isLowConfidence(List.of()));

        LostFoundService service = new LostFoundService(new InMemoryItemRepository(
                List.of(umbrella("ITEM-1", ItemColor.BLUE, Building.LIBRARY, 1))), null);
        List<MatchResult> weak = service.searchRuleOnly(budsQuery(null));
        assertTrue(weak.get(0).finalScore() < LostFoundService.CONFIDENCE_THRESHOLD);
        assertTrue(LostFoundService.isLowConfidence(weak));
    }

    @Test void 정답이_있으면_경고하지_않는다() {
        LostFoundService service = new LostFoundService(new InMemoryItemRepository(
                List.of(buds("ITEM-1", ItemColor.WHITE, Building.ENGINEERING, 3, LocalDate.of(2026, 11, 20)))), null);
        assertFalse(LostFoundService.isLowConfidence(service.searchRuleOnly(budsQuery(null))));
    }

    @Test void 정답이_분실_몇_주_뒤에_등록돼도_경고하지_않는다() {
        LostFoundService service = new LostFoundService(new InMemoryItemRepository(
                List.of(buds("ITEM-1", ItemColor.WHITE, Building.ENGINEERING, 3, LocalDate.of(2026, 12, 2)))), null);
        List<MatchResult> results = service.searchRuleOnly(budsQuery(LocalDate.of(2026, 11, 10)));
        assertTrue(results.get(0).finalScore() < 100, "날짜 점수는 깎였지만");
        assertFalse(LostFoundService.isLowConfidence(results), "경고 판단에서는 날짜를 빼므로 경고하지 않음");
    }

    @Test void 의미_점수가_낮으면_경고_판단에도_반영된다() {
        LostFoundService service = new LostFoundService(new InMemoryItemRepository(
                List.of(buds("ITEM-1", ItemColor.WHITE, Building.ENGINEERING, 3, LocalDate.of(2026, 11, 20)))), null);
        MatchResult r = service.searchRuleOnly(budsQuery(null)).get(0);
        MatchResult reranked = new MatchResult(r.item(), r.ruleScore(), 10,
                (int) Math.round(r.ruleScore() * 0.8 + 10 * 0.2), r.details(), r.reason());
        assertEquals(82, LostFoundService.confidenceScore(reranked));   // 100 × 0.8 + 10 × 0.2
        assertTrue(LostFoundService.isLowConfidence(List.of(reranked)));
    }

    @Test void 오프라인_파서는_32층을_2층으로_읽지_않는다() {
        LostFoundService service = emptyService();
        assertNull(service.parseRuleOnly("공학관에 32층에서 노트북 충전기").floor());
        assertEquals(Integer.valueOf(3), service.parseRuleOnly("공학관 3층").floor());
        assertEquals(Integer.valueOf(-1), service.parseRuleOnly("도서관 지하 1층").floor());
        assertEquals(Integer.valueOf(12), service.parseRuleOnly("본관 12층").floor());
        assertEquals(Integer.valueOf(-2), service.parseRuleOnly("자연관 지하 2층").floor());
    }

    @Test void 기숙사_동_번호는_기숙사로_인식한다() {
        LostFoundService service = emptyService();
        assertEquals(Building.DORMITORY, service.parseRuleOnly("104동 3층에서 우산 잃어버렸어요").building());
        assertEquals(Building.UNKNOWN, service.parseRuleOnly("2104동 아파트").building());
    }

    @Test void 기숙사_동_번호가_같은_물건이_위로_온다() {
        LostFoundService service = new LostFoundService(new InMemoryItemRepository(List.of(
                new lostfound.domain.GeneralItem("ITEM-1", ItemColor.BLUE, LocalDate.of(2026, 11, 20), Building.DORMITORY, 3,
                        "장우산", "우산", "105동 3층 휴게실", "손잡이 이름표"),
                new lostfound.domain.GeneralItem("ITEM-2", ItemColor.BLUE, LocalDate.of(2026, 11, 20), Building.DORMITORY, 3,
                        "장우산", "우산", "104동 3층 휴게실", "손잡이 스티커"))), null);
        SearchQuery q = service.parseRuleOnly("104동 3층에서 파란 우산 잃어버렸어요");
        assertEquals(Building.DORMITORY, q.building());
        assertEquals("ITEM-2", service.searchRuleOnly(q).get(0).item().getId());
    }

    @Test void 전체_목록은_경고_대상이_아니다() {
        LostFoundService service = new LostFoundService(new InMemoryItemRepository(
                List.of(umbrella("ITEM-1", ItemColor.BLUE, Building.LIBRARY, 1))), null);
        assertFalse(LostFoundService.isLowConfidence(service.listAllMatchable()));
    }

    @Test void 동의와_연락처가_있어야_신청된다() {
        LostFoundService service = emptyService();
        assertThrows(LostFoundException.class, () -> service.registerAlert(budsQuery(null), "010-1234-5678", false, TODAY));
        assertThrows(LostFoundException.class, () -> service.registerAlert(budsQuery(null), "전화주세요", true, TODAY));
        assertThrows(LostFoundException.class, () -> service.registerAlert(
                new SearchQuery(Category.UNKNOWN, ItemColor.WHITE, null, Building.UNKNOWN, null, "", ""),
                "010-1234-5678", true, TODAY));

        LostAlert a = service.registerAlert(budsQuery(null), " 010-1234-5678 ", true, TODAY);
        assertEquals("010-1234-5678", a.getContact());
        assertEquals(AlertStatus.WAITING, a.getStatus());
        assertEquals(1, service.listAlerts().size());
        assertNotNull(service.registerAlert(budsQuery(null), "student@sunmoon.ac.kr", true, TODAY));
    }

    @Test void 신청한_세부_설명의_개인정보는_가려서_저장한다() {
        LostFoundService service = emptyService();
        SearchQuery q = new SearchQuery(Category.ELECTRONICS, ItemColor.WHITE, null, Building.ENGINEERING, 3,
                "버즈 연락은 010-9999-8888", "버즈");
        LostAlert a = service.registerAlert(q, "010-1234-5678", true, TODAY);
        assertFalse(a.getDetailText().contains("010-9999-8888"), a.getDetailText());
    }

    @Test void 맞는_습득물이_등록되면_신청이_매칭된다() {
        LostFoundService service = emptyService();
        LostAlert a = service.registerAlert(budsQuery(LocalDate.of(2026, 11, 18)), "010-1234-5678", true, TODAY);

        // 분실 2주 뒤에 등록돼도 날짜 점수 때문에 놓치지 않는다
        List<LostFoundService.AlertMatch> matches = service.registerItem(
                buds("ITEM-7", ItemColor.WHITE, Building.ENGINEERING, 3, LocalDate.of(2026, 12, 2)));

        assertEquals(1, matches.size());
        assertEquals(a.getId(), matches.get(0).alert().getId());
        assertTrue(matches.get(0).score() >= LostFoundService.CONFIDENCE_THRESHOLD);
        LostAlert stored = service.listAlerts().get(0);
        assertEquals(AlertStatus.MATCHED, stored.getStatus());
        assertEquals("ITEM-7", stored.getMatchedItemId());
        assertEquals(1L, service.countMatchedAlerts());
    }

    @Test void 다른_물건이나_분실_전에_주운_물건은_매칭하지_않는다() {
        LostFoundService service = emptyService();
        service.registerAlert(budsQuery(LocalDate.of(2026, 11, 18)), "010-1234-5678", true, TODAY);

        assertTrue(service.registerItem(wallet("ITEM-8", ItemColor.BLACK, Building.LIBRARY, 2)).isEmpty());
        assertTrue(service.registerItem(
                buds("ITEM-9", ItemColor.WHITE, Building.ENGINEERING, 3, LocalDate.of(2026, 11, 10))).isEmpty(),
                "분실일보다 이틀 이상 먼저 주운 물건");
        assertEquals(AlertStatus.WAITING, service.listAlerts().get(0).getStatus());
    }

    @Test void 연락_완료하면_신청과_연락처가_지워진다() {
        LostFoundService service = emptyService();
        LostAlert a = service.registerAlert(budsQuery(null), "010-1234-5678", true, TODAY);
        service.completeAlert(a.getId());
        assertTrue(service.listAlerts().isEmpty());
    }

    @Test void 보관_기간_30일이_지난_신청은_지운다() {
        LostFoundService service = emptyService();
        service.registerAlert(budsQuery(null), "010-1111-2222", true, LocalDate.of(2026, 10, 1));
        service.registerAlert(budsQuery(null), "010-3333-4444", true, LocalDate.of(2026, 11, 20));
        assertEquals(1, service.purgeExpiredAlerts(TODAY));
        assertEquals("010-3333-4444", service.listAlerts().get(0).getContact());
    }

    @Test void 관리자_목록은_매칭된_신청을_먼저_보여_준다() {
        LostFoundService service = emptyService();
        service.registerAlert(new SearchQuery(Category.GENERAL, ItemColor.BLUE, null, Building.LIBRARY, 1, "우산", "우산"),
                "010-1111-2222", true, TODAY);
        LostAlert budsAlert = service.registerAlert(budsQuery(null), "010-3333-4444", true, TODAY.minusDays(3));
        service.registerItem(buds("ITEM-7", ItemColor.WHITE, Building.ENGINEERING, 3, TODAY));
        assertEquals(budsAlert.getId(), service.listAlerts().get(0).getId());
    }
}
