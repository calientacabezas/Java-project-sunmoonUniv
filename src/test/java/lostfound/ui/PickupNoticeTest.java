package lostfound.ui;

import lostfound.domain.Building;
import lostfound.domain.ElectronicsItem;
import lostfound.domain.GeneralItem;
import lostfound.domain.ItemColor;
import lostfound.domain.StorageLocation;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static lostfound.TestItems.buds;
import static org.junit.jupiter.api.Assertions.*;

class PickupNoticeTest {

    private static ElectronicsItem sampleBuds() {
        return buds("ITEM-001", ItemColor.WHITE, Building.ENGINEERING, 3, LocalDate.of(2026, 11, 22));
    }

    @Test void 수령_안내는_보관장소와_날짜와_물건으로_한_문단을_만든다() {
        ElectronicsItem item = sampleBuds();
        item.setStorageLocation(StorageLocation.LIBRARY_DESK);

        String notice = MatchResultPanel.pickupNotice(item);
        assertTrue(notice.startsWith("현재 [중앙도서관 1층 안내·대출 데스크]에서는 [2026-11-22]"), notice);
        assertTrue(notice.contains("[전자기기/갤럭시 버즈2 프로(흰색)]"), notice);
        assertTrue(notice.contains("신분증"), notice);
        assertFalse(notice.contains("\n"), "위 상세 영역과 겹치는 항목은 넣지 않음: " + notice);
    }

    @Test void 상세_정보는_보관장소를_포함해_항목별로_줄을_나눈다() {
        ElectronicsItem item = sampleBuds();
        String[] lines = MatchResultPanel.detailLines(item).split("\n");
        assertEquals("보관 장소: 본관 1층 116호", lines[0]);
        assertEquals("습득일: 2026-11-22", lines[1]);
        assertEquals("브랜드: 삼성", lines[2]);
        assertEquals("모델: 버즈2 프로", lines[3]);
        assertEquals("특이사항: " + item.getPublicDetail(), lines[4]);
        assertEquals("관리 번호: ITEM-001", lines[5]);
    }

    @Test void 비공개_특징은_안내와_상세_어디에도_나오지_않는다() {
        ElectronicsItem item = sampleBuds();
        assertFalse(item.getSecret().isBlank());
        assertFalse(MatchResultPanel.pickupNotice(item).contains(item.getSecret()));
        assertFalse(MatchResultPanel.detailLines(item).contains(item.getSecret()));
    }

    @Test void 공개_설명이_없으면_특이사항_줄은_생략한다() {
        GeneralItem item = new GeneralItem("ITEM-9", ItemColor.BLUE, LocalDate.of(2026, 11, 20), Building.LIBRARY, -1,
                "장우산", "우산", "", "손잡이 이름표");
        String detail = MatchResultPanel.detailLines(item);
        assertFalse(detail.contains("특이사항"), detail);
        assertTrue(detail.endsWith("관리 번호: ITEM-9"), detail);
    }
}