package lostfound.repository;

import lostfound.domain.AlertStatus;
import lostfound.domain.Building;
import lostfound.domain.Category;
import lostfound.domain.ItemColor;
import lostfound.domain.LostAlert;

import java.time.LocalDate;

/**
 * 분실 알림 신청 ↔ 텍스트 한 줄 변환 (텍스트 파일 저장소와 MySQL 저장소가 함께 쓴다).
 * 형식: id|createdAt|category|color|lostDate|building|floor|detail|contact|status|matchedItemId|matchedScore
 * 모르는 날짜·층은 빈 칸. 사용자가 입력한 글자 속 '|'와 줄바꿈은 공백으로 바꿔 형식이 깨지지 않게 한다.
 */
final class LostAlertCodec {

    static final int FIELD_COUNT = 12;

    private LostAlertCodec() {}

    static String[] fields(LostAlert a) {
        return new String[]{
                a.getId(), a.getCreatedAt().toString(), a.getCategory().name(), a.getColor().name(),
                a.getLostDate() == null ? "" : a.getLostDate().toString(), a.getBuilding().name(),
                a.getFloor() == null ? "" : String.valueOf(a.getFloor()),
                clean(a.getDetailText()), clean(a.getContact()), a.getStatus().name(),
                a.getMatchedItemId() == null ? "" : a.getMatchedItemId(), String.valueOf(a.getMatchedScore())
        };
    }

    static String toLine(LostAlert a) {
        return String.join("|", fields(a));
    }

    static LostAlert fromLine(String line) {
        return fromFields(line.split("\\|", -1));
    }

    static LostAlert fromFields(String[] f) {
        if (f.length != FIELD_COUNT) {
            throw new IllegalArgumentException("필드 수가 " + FIELD_COUNT + "개가 아님: " + f.length);
        }
        if (f[0].isBlank() || f[8].isBlank()) {
            throw new IllegalArgumentException("신청 번호나 연락처가 비어 있음");
        }
        return new LostAlert(
                f[0].trim(), LocalDate.parse(f[1].trim()), Category.valueOf(f[2].trim()), ItemColor.valueOf(f[3].trim()),
                f[4].isBlank() ? null : LocalDate.parse(f[4].trim()), Building.valueOf(f[5].trim()),
                f[6].isBlank() ? null : Integer.parseInt(f[6].trim()), f[7], f[8].trim(),
                AlertStatus.valueOf(f[9].trim()), f[10].trim(), f[11].isBlank() ? 0 : Integer.parseInt(f[11].trim()));
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('|', ' ').replace('\n', ' ').replace('\r', ' ');
    }
}
