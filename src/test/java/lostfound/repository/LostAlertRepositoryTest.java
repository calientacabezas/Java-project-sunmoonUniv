package lostfound.repository;

import lostfound.domain.AlertStatus;
import lostfound.domain.Building;
import lostfound.domain.Category;
import lostfound.domain.ItemColor;
import lostfound.domain.LostAlert;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LostAlertRepositoryTest {

    private static LostAlert sample(String id) {
        return new LostAlert(id, LocalDate.of(2026, 12, 2), Category.ELECTRONICS, ItemColor.WHITE,
                LocalDate.of(2026, 11, 18), Building.ENGINEERING, 3, "하얀 버즈 | 케이스", "010-1234-5678",
                AlertStatus.WAITING, null, 0);
    }

    @Test void 파일에_저장하고_다시_읽는다() throws Exception {
        Path dir = Files.createTempDirectory("alerts");
        Path file = dir.resolve("lost_alerts.txt");
        TextFileLostAlertRepository repo = new TextFileLostAlertRepository(file);
        LostAlert a = sample("ALERT-1");
        a.markMatched("ITEM-7", 92);
        repo.save(a);
        repo.save(sample("ALERT-2"));
        repo.delete("ALERT-2");

        List<LostAlert> reloaded = new TextFileLostAlertRepository(file).findAll();
        assertEquals(1, reloaded.size());
        LostAlert r = reloaded.get(0);
        assertEquals("ALERT-1", r.getId());
        assertEquals(AlertStatus.MATCHED, r.getStatus());
        assertEquals("ITEM-7", r.getMatchedItemId());
        assertEquals(92, r.getMatchedScore());
        assertEquals(LocalDate.of(2026, 11, 18), r.getLostDate());
        assertEquals(Integer.valueOf(3), r.getFloor());
        assertEquals("하얀 버즈   케이스", r.getDetailText(), "구분자 '|'는 공백으로 바뀜");
    }

    @Test void 모르는_날짜와_층은_빈칸으로_저장된다() {
        LostAlert a = new LostAlert("ALERT-3", LocalDate.of(2026, 12, 2), Category.WALLET_CARD, ItemColor.UNKNOWN,
                null, Building.UNKNOWN, null, "", "a@b.kr", AlertStatus.WAITING, null, 0);
        LostAlert back = LostAlertCodec.fromLine(LostAlertCodec.toLine(a));
        assertNull(back.getLostDate());
        assertNull(back.getFloor());
        assertNull(back.getMatchedItemId());
    }

    @Test void 여러_색상과_건물도_저장했다가_그대로_읽는다() {
        lostfound.matching.SearchQuery q = lostfound.matching.SearchQuery.of(Category.BAG_CLOTHING,
                java.util.List.of(ItemColor.BLACK, ItemColor.WHITE), null,
                java.util.List.of(Building.ENGINEERING, Building.MAIN_HALL), null, "후드티", "후드티");
        LostAlert back = LostAlertCodec.fromLine(LostAlertCodec.toLine(
                LostAlert.fromQuery("ALERT-9", LocalDate.of(2026, 12, 2), q, "010-0000-0000")));
        assertEquals(q.colors(), back.toQuery().colors());
        assertEquals(q.buildings(), back.toQuery().buildings());
    }

    @Test void 깨진_줄은_건너뛴다() throws Exception {
        Path file = Files.createTempDirectory("alerts").resolve("lost_alerts.txt");
        Files.writeString(file, "# version=1\n깨진줄\n" + LostAlertCodec.toLine(sample("ALERT-1")) + "\n", StandardCharsets.UTF_8);
        assertEquals(1, new TextFileLostAlertRepository(file).findAll().size());
    }

    @Test void 습득물_저장소를_따라_알림_저장소를_고른다() throws Exception {
        Path file = Files.createTempDirectory("alerts").resolve("lost_alerts.txt");
        assertInstanceOf(InMemoryLostAlertRepository.class,
                RepositoryFactory.createAlertRepository(new InMemoryItemRepository(List.of()), java.util.Map.of(), file));
        TextFileItemRepository textItems = new TextFileItemRepository(file.resolveSibling("items.txt"), List.of());
        assertInstanceOf(TextFileLostAlertRepository.class,
                RepositoryFactory.createAlertRepository(textItems, java.util.Map.of(), file));
    }
}
