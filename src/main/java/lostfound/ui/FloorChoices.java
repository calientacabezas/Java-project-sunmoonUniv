package lostfound.ui;

import lostfound.domain.Building;

import javax.swing.*;

/**
 * 건물을 고르면 층 선택 목록을 그 건물에 실제로 있는 층으로 바꿔 준다.
 * (예: 공학관 1층~7층, 본관 지하 1층~12층, 기숙사 1층~14층, 확인 전 건물은 지하 1층~14층)
 * 등록·검색·알림 신청 세 화면이 같은 규칙을 쓰도록 한 곳에 모았다.
 */
final class FloorChoices {

    /** "모름"을 뜻하는 값 (검색·알림 신청에서만 씀). */
    static final int UNKNOWN = 0;

    private FloorChoices() {}

    /**
     * 건물 선택에 맞춰 층 목록을 갱신하도록 묶는다.
     * @param allowUnknown true면 맨 앞에 "모름"을 둔다 (습득물 등록은 층을 반드시 골라야 하므로 false)
     */
    static void bind(JComboBox<Building> buildingBox, JComboBox<Integer> floorBox, boolean allowUnknown) {
        floorBox.setRenderer((list, val, idx, sel, focus) -> new DefaultListCellRenderer()
                .getListCellRendererComponent(list, val == null ? "" : text(val), idx, sel, focus));
        buildingBox.addActionListener(e -> refresh(buildingBox, floorBox, allowUnknown));
        refresh(buildingBox, floorBox, allowUnknown);
    }

    /** 여러 건물을 고를 수 있는 화면용: 고른 건물들의 층을 모두 합친 범위를 보여 준다. */
    static void bind(MultiChoiceCombo<Building> buildingChoice, JComboBox<Integer> floorBox, boolean allowUnknown) {
        floorBox.setRenderer((list, val, idx, sel, focus) -> new DefaultListCellRenderer()
                .getListCellRendererComponent(list, val == null ? "" : text(val), idx, sel, focus));
        Runnable refresh = () -> fill(floorBox, Building.floorOptionsFor(buildingChoice.getSelected()), allowUnknown);
        buildingChoice.addChangeListener(refresh);
        refresh.run();
    }

    private static void fill(JComboBox<Integer> floorBox, java.util.List<Integer> floors, boolean allowUnknown) {
        Integer previous = (Integer) floorBox.getSelectedItem();
        DefaultComboBoxModel<Integer> model = new DefaultComboBoxModel<>();
        if (allowUnknown) model.addElement(UNKNOWN);
        for (int f : floors) model.addElement(f);
        floorBox.setModel(model);
        select(floorBox, previous);
    }

    /** 층을 고른다. 그 건물에 없는 층이면 "모름"(또는 첫 층)으로 둔다. */
    static void select(JComboBox<Integer> floorBox, Integer floor) {
        DefaultComboBoxModel<Integer> model = (DefaultComboBoxModel<Integer>) floorBox.getModel();
        int target = floor == null ? UNKNOWN : floor;
        if (model.getIndexOf(target) >= 0) {
            floorBox.setSelectedItem(target);
        } else if (model.getSize() > 0) {
            floorBox.setSelectedIndex(0);
        }
    }

    private static void refresh(JComboBox<Building> buildingBox, JComboBox<Integer> floorBox, boolean allowUnknown) {
        Building b = (Building) buildingBox.getSelectedItem();
        fill(floorBox, (b == null ? Building.UNKNOWN : b).floorOptions(), allowUnknown);
    }

    static String text(int floor) {
        return floor == UNKNOWN ? "모름" : Building.floorText(floor);
    }
}
