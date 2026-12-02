package lostfound.ui;

import javax.swing.*;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.swing.plaf.basic.ComboPopup;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * 여러 개를 고를 수 있는 드롭다운. 다른 선택 상자(JComboBox)와 모양이 같고, 펼친 목록의 각 줄에 체크박스가 붙는다.
 * 항목을 눌러도 목록이 닫히지 않아 여러 개를 이어서 고를 수 있고, 바깥을 누르거나 Esc를 누르면 닫힌다.
 * 고른 순서대로 "검정, 흰색"처럼 보이며, 첫 번째로 고른 값이 대표값이다.
 *
 * JComboBox는 원래 하나만 고르는 부품이라, 선택(setSelectedItem)을 "체크 켜기/끄기"로 바꾸고
 * 항목을 누른 직후의 닫힘 요청 한 번만 무시하는 방식으로 만들었다.
 */
final class MultiChoiceCombo<E> extends JComboBox<Object> {

    /** 목록 맨 아래의 "모름(선택 해제)" 줄. 누르면 모두 해제하고 닫힌다. */
    private static final Object CLEAR = new Object();

    private final Function<E, String> label;
    private final List<E> options;
    private final List<E> selected = new ArrayList<>();
    private final List<Runnable> listeners = new ArrayList<>();
    private final String noneText;
    private boolean keepOpen;

    MultiChoiceCombo(List<E> options, Function<E, String> label, String noneText) {
        this.options = List.copyOf(options);
        this.label = label;
        this.noneText = noneText;

        DefaultComboBoxModel<Object> model = new DefaultComboBoxModel<>();
        for (E o : options) model.addElement(o);
        model.addElement(CLEAR);
        model.setSelectedItem(null);   // 콤보의 "선택값"은 쓰지 않는다 (표시는 selected 목록으로)
        setModel(model);
        setMaximumRowCount(Math.min(options.size() + 1, 16));   // 색상 14개도 스크롤 없이 한눈에

        DefaultListCellRenderer text = new DefaultListCellRenderer();
        JCheckBox check = new JCheckBox();
        check.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
        setRenderer((list, value, index, isSelected, focus) -> {
            if (index < 0) {   // 닫혀 있을 때 상자 안에 보이는 글자
                return text.getListCellRendererComponent(list, summary(), index, false, false);
            }
            if (value == CLEAR) {
                Component c = text.getListCellRendererComponent(list,
                        "모름".equals(noneText) ? "모름 (선택 해제)" : "선택 해제", index, isSelected, focus);
                if (!isSelected) c.setForeground(Theme.MUTED);
                return c;
            }
            @SuppressWarnings("unchecked") E e = (E) value;
            check.setText(label.apply(e));
            check.setSelected(selected.contains(e));
            check.setFont(list.getFont());
            check.setOpaque(true);
            check.setBackground(isSelected ? list.getSelectionBackground() : list.getBackground());
            check.setForeground(isSelected ? list.getSelectionForeground() : list.getForeground());
            return check;
        });
        setToolTipText("여러 개 고를 수 있어요. 처음 고른 것이 대표값이에요.");

        addPopupMenuListener(new PopupMenuListener() {
            @Override public void popupMenuWillBecomeVisible(PopupMenuEvent e) { keepOpen = false; }
            @Override public void popupMenuWillBecomeInvisible(PopupMenuEvent e) { keepOpen = false; }
            @Override public void popupMenuCanceled(PopupMenuEvent e) { keepOpen = false; }
        });
    }

    /** 목록에서 항목을 누르거나 Enter를 누르면 불린다: 하나만 고르는 대신 체크를 켜고 끈다. */
    @Override
    public void setSelectedItem(Object item) {
        if (item == null || !isPopupVisible()) return;   // 닫힌 상태의 화살표 키 등으로 값이 바뀌지 않게
        AWTEvent ev = EventQueue.getCurrentEvent();
        boolean commit = ev instanceof MouseEvent
                || (ev instanceof KeyEvent k && k.getKeyCode() == KeyEvent.VK_ENTER);
        if (!commit) {   // 목록 안에서 화살표로 이동 중: 강조만 옮긴다
            JList<?> list = popupList();
            if (list != null) {
                int i = ((DefaultComboBoxModel<?>) getModel()).getIndexOf(item);
                list.setSelectedIndex(i);
                list.ensureIndexIsVisible(i);
            }
            return;
        }
        if (item == CLEAR) {
            setSelected(List.of());
            return;   // 닫힘 요청을 막지 않으므로 목록이 닫힌다
        }
        @SuppressWarnings("unchecked") E e = (E) item;
        if (selected.contains(e)) selected.remove(e); else selected.add(e);
        keepOpen = true;   // 바로 뒤에 오는 닫힘 요청 한 번은 무시
        changed();
    }

    @Override
    public void setPopupVisible(boolean visible) {
        if (!visible && keepOpen) {
            keepOpen = false;
            return;
        }
        super.setPopupVisible(visible);
    }

    /** 글자를 쳐서 항목으로 건너뛰는 기능은 끈다 (체크가 의도치 않게 바뀌지 않도록). */
    @Override
    public boolean selectWithKeyChar(char keyChar) {
        return false;
    }

    List<E> getSelected() {
        return new ArrayList<>(selected);
    }

    void setSelected(List<E> values) {
        selected.clear();
        if (values != null) {
            for (E v : values) if (options.contains(v) && !selected.contains(v)) selected.add(v);
        }
        changed();
    }

    void addChangeListener(Runnable r) {
        listeners.add(r);
    }

    private String summary() {
        if (selected.isEmpty()) return noneText;
        List<String> names = new ArrayList<>();
        for (E v : selected) names.add(label.apply(v));
        return String.join(", ", names);
    }

    private void changed() {
        repaint();
        JList<?> list = popupList();
        if (list != null) list.repaint();
        listeners.forEach(Runnable::run);
    }

    private JList<?> popupList() {
        Object child = getUI() == null ? null : getUI().getAccessibleChild(this, 0);
        return child instanceof ComboPopup p ? p.getList() : null;
    }
}
