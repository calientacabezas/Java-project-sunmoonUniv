package lostfound.repository;

import lostfound.domain.LostAlert;
import lostfound.exception.LostFoundException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 분실 알림 신청 텍스트 파일 저장소 (data/lost_alerts.txt).
 * 습득물 파일 저장소와 같은 방식: 임시 파일에 쓴 뒤 바꿔치기, 깨진 줄은 건너뜀.
 * 연락처가 들어 있으므로 data/ 폴더는 .gitignore로 커밋되지 않는다.
 */
public class TextFileLostAlertRepository implements LostAlertRepository {

    public static final Path DEFAULT_PATH = Path.of("data", "lost_alerts.txt");
    private static final String HEADER = "# version=1\n"
            + "# id|createdAt|category|color|lostDate|building|floor|detail|contact|status|matchedItemId|matchedScore\n";

    private final Path file;
    private final Map<String, LostAlert> alerts = new LinkedHashMap<>();

    public TextFileLostAlertRepository(Path file) {
        this.file = file;
        if (Files.exists(file)) load();
    }

    private void load() {
        try {
            int lineNo = 0;
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                lineNo++;
                if (line.isBlank() || line.startsWith("#")) continue;
                try {
                    LostAlert a = LostAlertCodec.fromLine(line);
                    alerts.put(a.getId(), a);
                } catch (RuntimeException e) {
                    System.err.printf("[알림 저장소] %d번째 줄 건너뜀 (%s)%n", lineNo, e.getMessage());
                }
            }
        } catch (IOException e) {
            throw new LostFoundException("알림 신청 파일을 읽지 못했습니다: " + e.getMessage(), e);
        }
    }

    @Override
    public synchronized void save(LostAlert alert) {
        alerts.put(alert.getId(), alert);
        writeAll();
    }

    @Override
    public synchronized List<LostAlert> findAll() {
        return new ArrayList<>(alerts.values());
    }

    @Override
    public synchronized Optional<LostAlert> findById(String id) {
        return Optional.ofNullable(alerts.get(id));
    }

    @Override
    public synchronized void delete(String id) {
        if (alerts.remove(id) != null) writeAll();
    }

    private void writeAll() {
        StringBuilder sb = new StringBuilder(HEADER);
        for (LostAlert a : alerts.values()) sb.append(LostAlertCodec.toLine(a)).append('\n');
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, sb.toString(), StandardCharsets.UTF_8);
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new LostFoundException("알림 신청 파일에 쓰지 못했습니다: " + e.getMessage(), e);
        }
    }
}
