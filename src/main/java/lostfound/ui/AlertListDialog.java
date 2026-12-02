package lostfound.ui;

import lostfound.domain.AlertStatus;
import lostfound.domain.Item;
import lostfound.domain.LostAlert;
import lostfound.service.LostFoundService;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.util.List;
import java.util.Optional;

/**
 * 관리자 권한 탭에서만 여는 분실 알림 신청 목록. 연락처는 여기서만 보인다.
 * 맞는 습득물이 등록된 신청이 맨 위에 오고, 연락을 마치면 "연락 완료"로 신청(연락처 포함)을 지운다.
 * 화면 구성(배경·카드·표 머리글·행 색·배지)은 찾은 결과 탭과 같은 규칙을 따른다.
 */
public class AlertListDialog extends JDialog {

    private final LostFoundService service;
    private final DefaultTableModel model;
    private final JTable table;
    private final JLabel summary = Theme.muted(" ");
    private List<LostAlert> alerts = List.of();

    private AlertListDialog(Window owner, LostFoundService service) {
        super(owner, "분실 알림 신청 (관리자 전용)", ModalityType.APPLICATION_MODAL);
        this.service = service;

        String[] cols = {"상태", "신청 번호", "신청일", "찾는 물건", "연락처", "맞는 습득물"};
        model = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(model);
        styleTable();

        // 제목 줄: 찾은 결과 탭과 같은 제목·설명 구성
        JLabel title = new JLabel("분실 알림 신청");
        title.setFont(Theme.HEADLINE);
        title.setForeground(Theme.TEXT);
        JPanel titleRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        titleRow.setOpaque(false);
        titleRow.add(title);
        titleRow.add(Box.createHorizontalStrut(10));
        titleRow.add(Theme.chip("관리자 전용", Theme.DANGER_SOFT, Theme.DANGER));
        JPanel heading = new JPanel(new BorderLayout(0, 4));
        heading.setOpaque(false);
        heading.add(titleRow, BorderLayout.NORTH);
        heading.add(summary, BorderLayout.CENTER);

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Color.WHITE);
        scroll.setPreferredSize(new Dimension(1040, 340));
        JPanel listCard = Theme.card(null, scroll);
        listCard.setBorder(new EmptyBorder(6, 6, 6, 6));

        Theme.RoundButton done = Theme.successButton("연락 완료 (신청 삭제)");
        Theme.RoundButton close = Theme.ghostButton("닫기");
        done.addActionListener(e -> completeSelected());
        close.addActionListener(e -> dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        buttons.add(close);
        buttons.add(done);

        JPanel root = new JPanel(new BorderLayout(0, 16));
        root.setBackground(Theme.BG);
        root.setBorder(new EmptyBorder(20, 24, 20, 24));
        root.add(heading, BorderLayout.NORTH);
        root.add(listCard, BorderLayout.CENTER);
        root.add(buttons, BorderLayout.SOUTH);
        setContentPane(root);
        reload();
        pack();
        setLocationRelativeTo(owner);
    }

    private void styleTable() {
        table.setRowHeight(56);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setFillsViewportHeight(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFont(Theme.BODY);

        JTableHeader header = table.getTableHeader();
        header.setReorderingAllowed(false);
        header.setFont(Theme.font(Font.BOLD, 12));
        header.setBackground(Color.WHITE);
        header.setForeground(Theme.MUTED);
        header.setBorder(new MatteBorder(0, 0, 1, 0, Theme.BORDER));
        header.setPreferredSize(new Dimension(0, 36));

        int[] widths = {150, 90, 100, 300, 200, 200};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);

        table.setDefaultRenderer(Object.class, new BaseRenderer());
        table.getColumnModel().getColumn(0).setCellRenderer(new StatusRenderer());
        table.getColumnModel().getColumn(3).setCellRenderer(new ConditionRenderer());
        table.getColumnModel().getColumn(5).setCellRenderer(new MatchedRenderer());
    }

    private void reload() {
        alerts = service.listAlerts();
        model.setRowCount(0);
        for (LostAlert a : alerts) {
            model.addRow(new Object[]{"", a.getId(), a.getCreatedAt().toString(), "", a.getContact(), ""});
        }
        long matched = alerts.stream().filter(a -> a.getStatus() == AlertStatus.MATCHED).count();
        summary.setText(alerts.isEmpty()
                ? "아직 신청이 없습니다."
                : "신청 " + alerts.size() + "건 · 맞는 물건이 등록된 신청 " + matched
                + "건. 위에서부터 연락하고, 마치면 '연락 완료'로 연락처를 지웁니다.");
        if (!alerts.isEmpty()) table.setRowSelectionInterval(0, 0);
    }

    private void completeSelected() {
        int row = table.getSelectedRow();
        if (row < 0 || row >= alerts.size()) {
            JOptionPane.showMessageDialog(this, "목록에서 신청을 선택해 주세요.", "안내", JOptionPane.WARNING_MESSAGE);
            return;
        }
        LostAlert a = alerts.get(row);
        int ans = JOptionPane.showConfirmDialog(this,
                "[" + a.getId() + "] 연락을 마쳤나요?\n신청과 연락처가 삭제되며 되돌릴 수 없습니다.",
                "연락 완료", JOptionPane.YES_NO_OPTION);
        if (ans == JOptionPane.YES_OPTION) {
            service.completeAlert(a.getId());
            reload();
        }
    }

    public static void open(Component parent, LostFoundService service) {
        new AlertListDialog(SwingUtilities.getWindowAncestor(parent), service).setVisible(true);
    }

    // ── 렌더러: 찾은 결과 탭의 표와 같은 여백·글꼴·행 색 ─────────────────────

    private static class BaseRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focus, int row, int col) {
            JLabel l = (JLabel) super.getTableCellRendererComponent(t, v, sel, false, row, col);
            l.setBorder(new EmptyBorder(0, 10, 0, 10));
            l.setForeground(col == 2 ? Theme.MUTED : Theme.TEXT);
            l.setFont(col == 2 ? Theme.SMALL : Theme.BODY);
            l.setBackground(sel ? Theme.PRIMARY_SOFT : (row % 2 == 0 ? Color.WHITE : new Color(0xFAFBFD)));
            l.setIcon(null);
            l.setToolTipText(null);
            return l;
        }
    }

    private class StatusRenderer extends BaseRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focus, int row, int col) {
            JLabel cell = (JLabel) super.getTableCellRendererComponent(t, "", sel, focus, row, col);
            if (row >= alerts.size()) return cell;
            boolean matched = alerts.get(row).getStatus() == AlertStatus.MATCHED;
            Theme.Chip chip = Theme.chip(alerts.get(row).getStatus().label(),
                    matched ? Theme.DANGER_SOFT : Theme.NEUTRAL_SOFT, matched ? Theme.DANGER : Theme.MUTED);
            JPanel wrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 16));
            wrap.setBackground(cell.getBackground());
            wrap.add(chip);
            return wrap;
        }
    }

    private class ConditionRenderer extends BaseRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focus, int row, int col) {
            JLabel l = (JLabel) super.getTableCellRendererComponent(t, v, sel, focus, row, col);
            if (row < alerts.size()) {
                LostAlert a = alerts.get(row);
                String main = a.getCategory().label() + " · " + a.getColor().label();
                String sub = a.getBuilding().label()
                        + (a.getFloor() == null ? "" : " " + (a.getFloor() < 0 ? "지하 " + (-a.getFloor()) : a.getFloor()) + "층")
                        + (a.getLostDate() == null ? "" : " · " + a.getLostDate() + " 분실")
                        + (a.getDetailText().isBlank() ? "" : " · \"" + a.getDetailText() + "\"");
                // 표 칸 안에서 줄이 넘치지 않게 둘째 줄은 줄여서 보이고, 전체는 마우스를 올리면 보인다
                l.setText("<html><b>" + esc(main) + "</b><br><span style='color:#6B7280'>" + esc(shorten(sub, 34))
                        + "</span></html>");
                l.setToolTipText(a.conditionSummary());
            }
            return l;
        }
    }

    private class MatchedRenderer extends BaseRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focus, int row, int col) {
            JLabel l = (JLabel) super.getTableCellRendererComponent(t, v, sel, focus, row, col);
            if (row < alerts.size()) {
                LostAlert a = alerts.get(row);
                if (a.getMatchedItemId() == null) {
                    l.setText("-");
                    l.setForeground(Theme.MUTED);
                } else {
                    Optional<Item> item = service.findItem(a.getMatchedItemId());
                    l.setText("<html><b>" + esc(item.map(Item::getTitle).orElse("(삭제된 물건)")) + "</b><br>"
                            + "<span style='color:#6B7280'>" + esc(a.getMatchedItemId() + " · " + a.getMatchedScore() + "점")
                            + "</span></html>");
                }
            }
            return l;
        }
    }

    private static String shorten(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
