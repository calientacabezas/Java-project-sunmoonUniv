package lostfound.ui;

import lostfound.domain.Building;
import lostfound.domain.ElectronicsItem;
import lostfound.domain.GeneralItem;
import lostfound.domain.ItemColor;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static lostfound.TestItems.buds;
import static org.junit.jupiter.api.Assertions.*;

class PickupNoticeTest {

    @Test void 공개_정보로_수령_안내를_만든다() {
        ElectronicsItem item = buds("ITEM-007", ItemColor.WHITE, Building.ENGINEERING, 3, LocalDate.of(2026, 11, 23));
        String notice = MatchResultPanel.pickupNotice(item);
        assertTrue(notice.startsWith(MatchResultPanel.PICKUP_PLACE + "에서는 [2026-11-23]"), notice);
        assertTrue(notice.contains("[전자기기/갤럭시 버즈2 프로(흰색)]"), notice);
        assertTrue(notice.contains("습득 장소: " + Building.ENGINEERING.label() + " 3층"), notice);
        assertTrue(notice.contains("관리 번호: ITEM-007"), notice);
        assertTrue(notice.contains("특이사항: " + item.getPublicDetail()), notice);
        assertTrue(notice.contains("신분증"), notice);
    }

    @Test void 비공개_특징은_수령_안내에_절대_나오지_않는다() {
        ElectronicsItem item = buds("ITEM-007", ItemColor.WHITE, Building.ENGINEERING, 3, LocalDate.of(2026, 11, 23));
        assertFalse(item.getSecret().isBlank());
        assertFalse(MatchResultPanel.pickupNotice(item).contains(item.getSecret()));
    }

    @Test void 공개_설명이_없으면_특이사항은_없음() {
        GeneralItem item = new GeneralItem("ITEM-9", ItemColor.BLUE, LocalDate.of(2026, 11, 20), Building.LIBRARY, -1,
                "장우산", "우산", "버튼식", "손잡이 이름표");
        String notice = MatchResultPanel.pickupNotice(item);
        assertTrue(notice.contains("습득 장소: " + Building.LIBRARY.label() + " 지하 1층"), notice);
        if (item.getPublicDetail() == null || item.getPublicDetail().isBlank()) {
            assertTrue(notice.endsWith("특이사항: 없음"), notice);
        }
    }
}
