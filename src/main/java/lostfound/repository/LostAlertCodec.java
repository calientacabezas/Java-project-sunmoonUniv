package lostfound.repository;

import lostfound.domain.AlertStatus;
import lostfound.domain.Building;
import lostfound.domain.Category;
import lostfound.domain.ItemColor;
import lostfound.domain.LostAlert;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 분실 알림 신청 ↔ 텍스트 한 줄 변환 (텍스트 파일 저장소와 MySQL 저장소가 함께 쓴다).
 * 형식: id|createdAt|category|color|lostDate|building|floor|detail|contact|status|matchedItemId|matchedScore
 * 모르는 날짜·층은 빈 칸. 사용자가 입력한 글자 속 '|'와 줄바꿈은 공백으로 바꿔 형식이 깨지지 않게 한다.
 * 색상·건물이 여러 개면 쉼표로 잇는다 (예: BLACK,WHITE / ENGINEERING,MAIN_HALL). 첫 번째가 대표값.
 */
final class LostAlertCodec {

    static final int FIELD_COUNT = 12;

    private LostAlertCodec() {}

    static String[] fields(LostAlert a) {
        return new String[]{
                a.getId(), a.getCreatedAt().toString(), a.getCategory().name(),
                join(a.getColor(), a.getMoreColors()),
                a.getLostDate() == null ? "" : a.getLostDate().toString(), join(a.getBuilding(), a.getMoreBuildings()),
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
        List<ItemColor> colors = split(f[3], ItemColor.class);
        List<Building> buildings = split(f[5], Building.class);
        return new LostAlert(
                f[0].trim(), LocalDate.parse(f[1].trim()), Category.valueOf(f[2].trim()), colors.get(0),
                f[4].isBlank() ? null : LocalDate.parse(f[4].trim()), buildings.get(0),
                f[6].isBlank() ? null : Integer.parseInt(f[6].trim()), f[7], f[8].trim(),
                AlertStatus.valueOf(f[9].trim()), f[10].trim(), f[11].isBlank() ? 0 : Integer.parseInt(f[11].trim()),
                colors.subList(1, colors.size()), buildings.subList(1, buildings.size()));
    }

    private static <E extends Enum<E>> String join(E first, List<E> more) {
        StringBuilder sb = new StringBuilder(first.name());
        for (E e : more) sb.append(',').append(e.name());
        return sb.toString();
    }

    private static <E extends Enum<E>> List<E> split(String field, Class<E> type) {
        List<E> out = new ArrayList<>();
        for (String part : field.split(",")) out.add(Enum.valueOf(type, part.trim()));
        return out;
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('|', ' ').replace('\n', ' ').replace('\r', ' ');
    }
}
