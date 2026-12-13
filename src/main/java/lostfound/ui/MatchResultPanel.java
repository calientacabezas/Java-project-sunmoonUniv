package lostfound.ui;

import lostfound.domain.Item;
import lostfound.matching.MatchResult;
import lostfound.matching.ScoreDetail;
import lostfound.matching.SearchQuery;
import lostfound.service.LostFoundService;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * 3번·4번 탭: 매칭 후보 목록(사진·보관 장소·점수 배지), 선택 물품 상세(큰 사진·규칙별 점수 막대), 관리자 회수 승인.
 * allowApproval=false이면 승인 카드를 숨기고 수령 안내 카드를 표시한다.
 */
public class MatchResultPanel extends JPanel {

    private static final int THUMB = 52;
    private static final int PHOTO = 120;
    private static final String SECRET_HIDDEN_TEXT = "비공개 · 승인 버튼을 누르면 관리자 확인 창에만 표시됩니다";

    private final LostFoundService service;
    private final Runnable onApprovalCompleted;
    private final boolean allowApproval;

    private final DefaultTableModel tableModel;
    private final JTable resultTable;
    private final JLabel summaryLabel = Theme.muted("");
    // 찾은 결과 탭: 1위 점수가 낮을 때 띄우는 경고와 분실 알림 신청 버튼
    private final Theme.RoundedPanel warningBanner = new Theme.RoundedPanel(Theme.DANGER_SOFT, new Color(0xF5C2C2));
    private final JLabel warningTitle = new JLabel(" ");
    private final JLabel warningSub = Theme.muted(" ");
    private final Theme.RoundButton warningRequestBtn = Theme.primaryButton("새 물건 알림 신청");
    // 점수가 충분히 높아도 결과가 마음에 들지 않으면 직접 신청할 수 있게 항상 보이는 안내 띠
    private final Theme.RoundedPanel requestBar = new Theme.RoundedPanel(Theme.PRIMARY_SOFT, new Color(0xC9D8F5));
    private final JLabel requestSub = Theme.muted(" ");
    private final Theme.RoundButton requestBarBtn = Theme.ghostButton("새 물건 알림 신청");
    private SearchQuery lastQuery;
    // 관리자 권한 탭: 분실 알림 신청 목록 버튼
    private final Theme.RoundButton alertsBtn = Theme.ghostButton("분실 알림 신청");

    // 상세 영역 (긴 제목·배지·설명이 잘리지 않도록 자동 줄바꿈 컴포넌트 사용)
    private final JLabel photoLabel = new JLabel("", SwingConstants.CENTER);
    private final JTextArea nameArea = createWrapTextArea(Theme.TITLE, Theme.TEXT);
    private final JPanel chipRow = new JPanel(new WrapFlowLayout(FlowLayout.LEFT, 4, 4));
    private final JTextArea publicDetailArea = createWrapTextArea(Theme.SMALL, Theme.MUTED);
    private final JPanel scoreRows = new JPanel();
    private final JLabel reasonLabel = new JLabel(" ");
    private final JTextField verifierNoteField = new JTextField();
    // 수령 안내 (일반 결과 탭에서만 표시)
    private final JTextArea pickupNoticeArea = createWrapTextArea(Theme.SMALL, Theme.TEXT);
    private final Theme.RoundButton approveBtn = Theme.successButton("소유자 확인 후 반환 승인");

    private List<MatchResult> currentResults = new ArrayList<>();

    public MatchResultPanel(LostFoundService service, Runnable onApprovalCompleted) {
        this(service, onApprovalCompleted, true);
    }

    public MatchResultPanel(LostFoundService service, Runnable onApprovalCompleted, boolean allowApproval) {
        this.service = service;
        this.onApprovalCompleted = onApprovalCompleted;
        this.allowApproval = allowApproval;

        setLayout(new BorderLayout(16, 16));
        setBackground(Theme.BG);
        setBorder(new EmptyBorder(20, 24, 20, 24));

        JPanel heading = new JPanel(new BorderLayout(0, 4));
        heading.setOpaque(false);
        JLabel title = new JLabel(allowApproval ? "관리자 권한 · 회수 승인" : "찾은 결과");
        title.setFont(Theme.HEADLINE);
        title.setForeground(Theme.TEXT);
        heading.add(title, BorderLayout.NORTH);
        heading.add(summaryLabel, BorderLayout.CENTER);
        if (allowApproval) {
            alertsBtn.addActionListener(e -> {
                AlertListDialog.open(this, service);
                refreshAlertsButton();
            });
            JPanel titleRow = new JPanel(new BorderLayout());
            titleRow.setOpaque(false);
            titleRow.add(title, BorderLayout.WEST);
            titleRow.add(alertsBtn, BorderLayout.EAST);
            heading.add(titleRow, BorderLayout.NORTH);
        } else {
            heading.add(buildWarningBanner(), BorderLayout.SOUTH);
        }
        add(heading, BorderLayout.NORTH);

        // ── 목록 ──
        String[] cols = {"사진", "순위", "물품", "습득 위치", "보관 장소", "점수", "추천 이유"};
        tableModel = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        resultTable = new JTable(tableModel);
        styleTable();
        resultTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) refreshSelectionDetail();
        });
        JScrollPane tableScroll = new JScrollPane(resultTable);
        tableScroll.setBorder(BorderFactory.createEmptyBorder());
        tableScroll.getViewport().setBackground(Color.WHITE);
        JPanel listCard = Theme.card(null, tableScroll);
        listCard.setBorder(new EmptyBorder(6, 6, 6, 6));

        add(listCard, BorderLayout.CENTER);
        add(buildDetailPanel(), BorderLayout.EAST);
    }

    // ── 목록 스타일 ─────────────────────────────────────

    private void styleTable() {
        resultTable.setRowHeight(THUMB + 16);
        resultTable.setShowGrid(false);
        resultTable.setIntercellSpacing(new Dimension(0, 0));
        resultTable.setFillsViewportHeight(true);
        resultTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        resultTable.setFont(Theme.BODY);

        JTableHeader header = resultTable.getTableHeader();
        header.setReorderingAllowed(false);
        header.setFont(Theme.font(Font.BOLD, 12));
        header.setBackground(Color.WHITE);
        header.setForeground(Theme.MUTED);
        header.setBorder(new MatteBorder(0, 0, 1, 0, Theme.BORDER));
        header.setPreferredSize(new Dimension(0, 36));

        int[] widths = {THUMB + 20, 46, 180, 110, 175, 74, 220};
        for (int i = 0; i < widths.length; i++) {
            resultTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        resultTable.getColumnModel().getColumn(0).setMaxWidth(THUMB + 24);
        resultTable.getColumnModel().getColumn(1).setMaxWidth(56);
        resultTable.getColumnModel().getColumn(5).setMaxWidth(84);

        resultTable.setDefaultRenderer(Object.class, new BaseRenderer());
        resultTable.getColumnModel().getColumn(0).setCellRenderer(new PhotoRenderer());
        resultTable.getColumnModel().getColumn(2).setCellRenderer(new ItemRenderer());
        resultTable.getColumnModel().getColumn(5).setCellRenderer(new ScoreRenderer());
    }

    /** 줄무늬 배경·선택 색·여백을 적용하는 기본 렌더러. */
    private static class BaseRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focus, int row, int col) {
            JLabel l = (JLabel) super.getTableCellRendererComponent(t, v, sel, false, row, col);
            l.setBorder(new EmptyBorder(0, 10, 0, 10));
            l.setForeground(col == 6 ? Theme.MUTED : (col == 4 ? Theme.PRIMARY_DARK : Theme.TEXT));
            l.setFont(col == 6 ? Theme.SMALL : (col == 4 ? Theme.BODY_BOLD : Theme.BODY));
            l.setBackground(sel ? Theme.PRIMARY_SOFT : (row % 2 == 0 ? Color.WHITE : new Color(0xFAFBFD)));
            l.setHorizontalAlignment(col == 1 ? CENTER : LEFT);
            return l;
        }
    }

    private class PhotoRenderer extends BaseRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focus, int row, int col) {
            JLabel l = (JLabel) super.getTableCellRendererComponent(t, "", sel, focus, row, col);
            l.setHorizontalAlignment(CENTER);
            if (row < currentResults.size()) {
                l.setIcon(Images.thumbnail(currentResults.get(row).item(), THUMB, THUMB));
            }
            return l;
        }
    }

    /** 물품명(굵게) + 종류·색상(회색) 두 줄. */
    private class ItemRenderer extends BaseRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focus, int row, int col) {
            JLabel l = (JLabel) super.getTableCellRendererComponent(t, v, sel, focus, row, col);
            l.setIcon(null);
            if (row < currentResults.size()) {
                Item item = currentResults.get(row).item();
                l.setText("<html><b>" + esc(item.getTitle()) + "</b><br><span style='color:#6B7280'>"
                        + esc(item.getCategory().label() + " · " + item.colorLabels()) + "</span></html>");
            }
            return l;
        }
    }

    /** 점수를 둥근 배지로 표시 (80+ 초록, 50+ 주황, 그 밖 회색). 전체 목록은 '-'. */
    private class ScoreRenderer extends BaseRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focus, int row, int col) {
            JLabel cell = (JLabel) super.getTableCellRendererComponent(t, "", sel, focus, row, col);
            if (row >= currentResults.size()) return cell;
            MatchResult r = currentResults.get(row);
            boolean listing = r.details().isEmpty();
            Color[] c = Theme.scoreColors(r.finalScore());
            Theme.Chip chip = Theme.chip(listing ? "-" : r.finalScore() + "점",
                    listing ? Theme.NEUTRAL_SOFT : c[0], listing ? Theme.MUTED : c[1]);
            JPanel wrap = new JPanel(new GridBagLayout());
            wrap.setBackground(cell.getBackground());
            wrap.add(chip);
            return wrap;
        }
    }

    // ── 상세 영역 ──────────────────────────────────────

    private JComponent buildDetailPanel() {
        JPanel detail = new ViewportWidthPanel();
        detail.setLayout(new BoxLayout(detail, BoxLayout.Y_AXIS));
        detail.setOpaque(false);

        photoLabel.setPreferredSize(new Dimension(PHOTO, PHOTO));
        photoLabel.setVerticalAlignment(SwingConstants.TOP);
        chipRow.setOpaque(false);
        reasonLabel.setFont(Theme.SMALL);
        reasonLabel.setForeground(Theme.MUTED);
        scoreRows.setOpaque(false);
        scoreRows.setLayout(new GridBagLayout());

        // 위: 사진(왼쪽) + 이름·배지·공개 정보(오른쪽)
        JPanel info = new JPanel();
        info.setOpaque(false);
        info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
        info.add(left(nameArea));
        info.add(Box.createVerticalStrut(4));
        info.add(left(chipRow));
        info.add(Box.createVerticalStrut(4));
        info.add(left(publicDetailArea));

        JPanel top = new JPanel(new BorderLayout(12, 0)) {
            @Override
            public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        top.setOpaque(false);
        top.add(photoLabel, BorderLayout.WEST);
        top.add(info, BorderLayout.CENTER);

        detail.add(left(top));
        detail.add(Box.createVerticalStrut(16));
        detail.add(left(Theme.label("점수 근거")));
        detail.add(Box.createVerticalStrut(6));
        detail.add(left(scoreRows));
        detail.add(Box.createVerticalStrut(6));
        detail.add(left(reasonLabel));

        JScrollPane detailScroll = new JScrollPane(detail,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        detailScroll.setBorder(BorderFactory.createEmptyBorder());
        detailScroll.setOpaque(false);
        detailScroll.getViewport().setOpaque(false);
        detailScroll.getVerticalScrollBar().setUnitIncrement(16);
        JPanel detailCard = Theme.card(null, detailScroll);

        JPanel column = new JPanel(new BorderLayout(0, 16));
        column.setOpaque(false);
        column.setPreferredSize(new Dimension(400, 0));
        column.add(detailCard, BorderLayout.CENTER);

        if (allowApproval) {
            JPanel approval = new JPanel(new GridBagLayout());
            approval.setOpaque(false);
            GridBagConstraints g = new GridBagConstraints();
            g.gridx = 0; g.fill = GridBagConstraints.HORIZONTAL; g.weightx = 1; g.insets = new Insets(0, 0, 8, 0);
            JLabel lock = new JLabel(SECRET_HIDDEN_TEXT);
            lock.setFont(Theme.SMALL);
            lock.setForeground(Theme.DANGER);
            g.gridy = 0; approval.add(lock, g);
            verifierNoteField.putClientProperty("JTextField.placeholderText", "소유자가 말한 특징 (예: 강아지 스티커)");
            g.gridy = 1; approval.add(verifierNoteField, g);
            approveBtn.addActionListener(e -> handleApprove());
            g.gridy = 2; g.insets = new Insets(4, 0, 0, 0); approval.add(approveBtn, g);
            JPanel approvalCard = Theme.card("관리자 회수 승인", approval);
            column.add(approvalCard, BorderLayout.SOUTH);
        } else {
            JTextArea tip = createWrapTextArea(Theme.SMALL, Theme.PRIMARY);
            tip.setText("※ 해당 보관 장소에 방문해 위의 관리 번호를 말하면 빨리 찾을 수 있어요. 관리자가 물건의 숨은 특징"
                    + "(스티커, 안에 든 물건 등)을 여쭤보니 기억해 오세요.");
            JPanel pickup = new JPanel();
            pickup.setOpaque(false);
            pickup.setLayout(new BoxLayout(pickup, BoxLayout.Y_AXIS));
            pickup.add(left(pickupNoticeArea));
            pickup.add(Box.createVerticalStrut(10));
            pickup.add(left(tip));
            pickupNoticeArea.setText("목록에서 물건을 선택하면 보관 장소와 수령 방법이 표시됩니다.");
            column.add(Theme.card("찾으러 가기 전에", pickup), BorderLayout.SOUTH);
        }

        return column;
    }

    /** 선택한 물건의 실제 보관 장소를 포함한 수령 안내 문구. */
    static String pickupNotice(Item item) {
        return "현재 [" + item.getStorageLocation().label() + "]에서는 [" + item.getFoundDate() + "] 습득된 ["
                + item.getCategory().label() + "/" + item.getTitle() + "(" + item.colorLabels() + ")]"
                + "을(를) 보관하고 있습니다. 분실하신 분은 학생증 등 본인을 확인할 수 있는 신분증을 "
                + "지참하여 해당 보관 장소에 방문해 수령하시기 바랍니다.";
    }

    /** 상세 영역의 공개 정보 및 보관 장소를 항목별로 한 줄씩 만든다. */
    static String detailLines(Item item) {
        StringBuilder sb = new StringBuilder("보관 장소: ").append(item.getStorageLocation().label());
        sb.append("\n습득일: ").append(item.getFoundDate());
        for (String part : item.specificSummary().split(" / ")) {
            if (!part.isBlank()) sb.append('\n').append(part.trim());
        }
        if (item.getPublicDetail() != null && !item.getPublicDetail().isBlank()) {
            sb.append("\n특이사항: ").append(item.getPublicDetail().trim());
        }
        sb.append("\n관리 번호: ").append(item.getId());
        return sb.toString();
    }

    /** 자동 줄바꿈이 적용되고 BoxLayout에서 높이를 정확히 잡는 읽기 전용 텍스트 영역. */
    private static JTextArea createWrapTextArea(Font font, Color fg) {
        JTextArea area = new JTextArea() {
            @Override
            public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        area.setFont(font);
        area.setForeground(fg);
        area.setOpaque(false);
        area.setEditable(false);
        area.setFocusable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBorder(BorderFactory.createEmptyBorder());
        return area;
    }

    /** 폭에 맞춰 줄바꿈될 때 실제 세로 높이를 정확히 계산하는 FlowLayout. */
    private static final class WrapFlowLayout extends FlowLayout {
        WrapFlowLayout(int align, int hgap, int vgap) {
            super(align, hgap, vgap);
        }

        @Override
        public Dimension preferredLayoutSize(Container target) {
            return layoutSize(target, true);
        }

        @Override
        public Dimension minimumLayoutSize(Container target) {
            Dimension minimum = layoutSize(target, false);
            minimum.width -= (getHgap() + 1);
            return minimum;
        }

        private Dimension layoutSize(Container target, boolean preferred) {
            synchronized (target.getTreeLock()) {
                int targetWidth = target.getWidth();
                Container container = target;
                while (container.getWidth() == 0 && container.getParent() != null) {
                    container = container.getParent();
                }
                if (targetWidth == 0) {
                    targetWidth = container.getWidth();
                }
                if (targetWidth <= 0) {
                    targetWidth = 210;
                }

                Insets insets = target.getInsets();
                int maxWidth = targetWidth - (insets.left + insets.right + getHgap() * 2);
                Dimension dim = new Dimension(0, 0);
                int rowWidth = 0;
                int rowHeight = 0;

                for (int i = 0; i < target.getComponentCount(); i++) {
                    Component m = target.getComponent(i);
                    if (!m.isVisible()) continue;
                    Dimension d = preferred ? m.getPreferredSize() : m.getMinimumSize();
                    if (rowWidth + d.width > maxWidth && rowWidth > 0) {
                        dim.width = Math.max(dim.width, rowWidth);
                        dim.height += rowHeight + getVgap();
                        rowWidth = 0;
                        rowHeight = 0;
                    }
                    if (rowWidth != 0) {
                        rowWidth += getHgap();
                    }
                    rowWidth += d.width;
                    rowHeight = Math.max(rowHeight, d.height);
                }
                dim.width = Math.max(dim.width, rowWidth);
                dim.height += rowHeight;
                dim.width += insets.left + insets.right + getHgap() * 2;
                dim.height += insets.top + insets.bottom + getVgap() * 2;
                return dim;
            }
        }
    }

    /** 스크롤 창의 폭에 맞춰 늘어나고 줄어드는 패널 (가로로 잘리지 않게). */
    private static final class ViewportWidthPanel extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    private static JComponent left(JComponent c) {
        c.setAlignmentX(LEFT_ALIGNMENT);
        return c;
    }

    /** 조건 없이 전체 목록을 보여 줄 때 (경고를 띄우지 않음). */
    public void updateResults(List<MatchResult> results) {
        updateResults(results, null);
    }

    /** 검색 결과를 보여 준다. query가 있으면 1위 점수를 보고 "아직 없을 수 있음" 경고를 판단한다. */
    public void updateResults(List<MatchResult> results, SearchQuery query) {
        this.lastQuery = query;
        refreshWarning(results);
        if (allowApproval) refreshAlertsButton();
        this.currentResults = results;
        tableModel.setRowCount(0);
        boolean listing = !results.isEmpty() && results.get(0).details().isEmpty();

        for (int i = 0; i < results.size(); i++) {
            MatchResult r = results.get(i);
            Item item = r.item();
            tableModel.addRow(new Object[]{
                    "",
                    listing ? String.valueOf(i + 1) : (i + 1) + "위",
                    item.getTitle(),
                    item.getBuilding().label() + " " + floorText(item.getFloor()),
                    item.getStorageLocation().label(),
                    r.finalScore(),
                    r.reason()
            });
        }

        summaryLabel.setText(results.isEmpty() ? "조건에 맞는 보관 중인 물건이 없습니다. 조건을 '모름'으로 바꿔 넓게 찾아 보세요."
                : listing ? "보관 중인 물건 " + results.size() + "건 (최근 습득 순)"
                : "가능성이 높은 순서로 " + results.size() + "건을 찾았어요. 행을 누르면 오른쪽에 자세한 근거와 보관 장소가 보입니다.");

        approveBtn.setEnabled(!results.isEmpty());
        if (!results.isEmpty()) {
            resultTable.setRowSelectionInterval(0, 0);
        } else {
            clearDetail();
        }
    }

    private JComponent buildWarningBanner() {
        warningTitle.setFont(Theme.font(Font.BOLD, 14));
        warningTitle.setForeground(Theme.DANGER);
        JPanel texts = new JPanel(new GridLayout(2, 1, 0, 2));
        texts.setOpaque(false);
        texts.add(warningTitle);
        texts.add(warningSub);
        warningRequestBtn.addActionListener(e -> AlertRequestDialog.open(this, service, lastQuery));
        warningBanner.setLayout(new BorderLayout(12, 0));
        warningBanner.setBorder(new EmptyBorder(10, 14, 10, 14));
        warningBanner.add(texts, BorderLayout.CENTER);
        warningBanner.add(warningRequestBtn, BorderLayout.EAST);
        warningBanner.setVisible(false);

        JLabel requestTitle = new JLabel("찾는 물건이 목록에 없나요?");
        requestTitle.setFont(Theme.font(Font.BOLD, 14));
        requestTitle.setForeground(Theme.PRIMARY_DARK);
        JPanel requestTexts = new JPanel(new GridLayout(2, 1, 0, 2));
        requestTexts.setOpaque(false);
        requestTexts.add(requestTitle);
        requestTexts.add(requestSub);
        requestBarBtn.addActionListener(e -> AlertRequestDialog.open(this, service, lastQuery));
        requestBar.setLayout(new BorderLayout(12, 0));
        requestBar.setBorder(new EmptyBorder(10, 14, 10, 14));
        requestBar.add(requestTexts, BorderLayout.CENTER);
        requestBar.add(requestBarBtn, BorderLayout.EAST);
        requestBar.setVisible(false);

        JPanel stack = new JPanel();
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        stack.setOpaque(false);
        warningBanner.setAlignmentX(LEFT_ALIGNMENT);
        requestBar.setAlignmentX(LEFT_ALIGNMENT);
        stack.add(warningBanner);
        stack.add(requestBar);
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);
        wrap.setBorder(new EmptyBorder(8, 0, 0, 0));
        wrap.add(stack, BorderLayout.CENTER);
        return wrap;
    }

    /**
     * 검색 결과 화면(관리자 탭 제외)에는 [새 물건 알림 신청] 버튼을 항상 보인다.
     * 결과가 없거나 1위 점수가 기준(85점)보다 낮으면 빨간 경고 띠로, 그렇지 않으면 파란 안내 띠로 보여 준다.
     * 점수는 조건이 적을수록(색상·건물이 "모름") 높게 나올 수 있어, 경고가 없어도 사용자가 직접 신청할 수 있어야 한다.
     */
    private void refreshWarning(List<MatchResult> results) {
        boolean searched = !allowApproval && lastQuery != null;   // 조건 검색 결과일 때만 (전체 목록 보기는 제외)
        boolean canRequest = AlertRequestDialog.canRequest(lastQuery);
        boolean show = searched && LostFoundService.isLowConfidence(results);
        String needCondition = "물건 종류나 특징을 입력하고 다시 검색하면 신청할 수 있어요.";
        warningRequestBtn.setEnabled(canRequest);
        requestBarBtn.setEnabled(canRequest);
        requestSub.setText(canRequest
                ? "알림을 신청하면 맞는 물건이 새로 등록될 때 연락드려요."
                : needCondition);
        requestBar.setVisible(searched && !show);
        if (show) {
            warningTitle.setText(results.isEmpty()
                    ? "조건에 맞는 물건이 아직 등록되지 않았어요."
                    : "찾으시는 물건이 아직 등록되지 않았을 수 있어요.");
            warningSub.setText(results.isEmpty()
                    ? "알림을 신청하면 맞는 물건이 들어올 때 연락드려요."
                    : "1위 물건도 말씀하신 조건과 충분히 맞지 않아요. 알림을 신청하면 맞는 물건이 들어올 때 연락드려요.");
        }
        if (show && !canRequest) warningSub.setText(needCondition);
        warningBanner.setVisible(show);
    }

    private void refreshAlertsButton() {
        long matched = service.countMatchedAlerts();
        alertsBtn.setText(matched > 0 ? "분실 알림 신청 · 맞는 물건 " + matched + "건" : "분실 알림 신청");
        alertsBtn.setForeground(matched > 0 ? Theme.DANGER : Theme.TEXT);
    }

    private void clearDetail() {
        photoLabel.setIcon(null);
        photoLabel.setText("선택 없음");
        nameArea.setText(" ");
        chipRow.removeAll();
        publicDetailArea.setText(" ");
        scoreRows.removeAll();
        reasonLabel.setText(" ");
        pickupNoticeArea.setText("목록에서 물건을 선택하면 보관 장소와 수령 방법이 표시됩니다.");
        revalidate();
        repaint();
    }

    private void refreshSelectionDetail() {
        int idx = resultTable.getSelectedRow();
        if (idx < 0 || idx >= currentResults.size()) return;

        MatchResult r = currentResults.get(idx);
        Item item = r.item();

        ImageIcon big = Images.scaled(item.getPhotoPath(), PHOTO, PHOTO);
        photoLabel.setText(null);
        photoLabel.setIcon(big != null ? big : Images.placeholder(item, PHOTO, PHOTO));

        nameArea.setText(item.getTitle());
        chipRow.removeAll();
        chipRow.add(Theme.chip(item.getCategory().label(), Theme.PRIMARY_SOFT, Theme.PRIMARY_DARK));
        chipRow.add(Theme.chip(item.colorLabels(), Theme.NEUTRAL_SOFT, Theme.TEXT));
        chipRow.add(Theme.chip(item.getBuilding().label() + " " + floorText(item.getFloor()), Theme.NEUTRAL_SOFT, Theme.TEXT));

        publicDetailArea.setText(detailLines(item));
        pickupNoticeArea.setText(pickupNotice(item));

        scoreRows.removeAll();
        if (r.details().isEmpty()) {
            scoreRows.add(Theme.muted("검색 조건 없이 전체 목록을 보고 있어요."));
            reasonLabel.setText(" ");
        } else {
            GridBagConstraints g = new GridBagConstraints();
            g.insets = new Insets(3, 0, 3, 8);
            g.anchor = GridBagConstraints.WEST;
            int row = 0;
            for (ScoreDetail d : r.details()) {
                g.gridy = row++;
                g.gridx = 0; g.weightx = 0; g.fill = GridBagConstraints.NONE;
                JLabel name = new JLabel(d.ruleName());
                name.setFont(Theme.SMALL);
                name.setForeground(Theme.TEXT);
                name.setPreferredSize(new Dimension(56, 18));
                scoreRows.add(name, g);
                g.gridx = 1; g.weightx = 1; g.fill = GridBagConstraints.HORIZONTAL;
                Theme.ScoreBar bar = new Theme.ScoreBar(d.earned(), d.max(), d.comparable());
                bar.setPreferredSize(new Dimension(120, 14));
                scoreRows.add(bar, g);
                g.gridx = 2; g.weightx = 0; g.fill = GridBagConstraints.NONE;
                JLabel val = new JLabel(d.comparable() ? d.earned() + " / " + d.max() : "모름");
                val.setFont(Theme.SMALL);
                val.setForeground(d.comparable() ? Theme.TEXT : Theme.MUTED);
                scoreRows.add(val, g);
            }
            String semantic = r.semanticScore() > 0 && r.semanticScore() != r.ruleScore()
                    ? " · AI 의미 점수 " + r.semanticScore() : "";
            reasonLabel.setText(html("최종 " + r.finalScore() + "점 (규칙 " + r.ruleScore() + "점" + semantic + ")<br>"
                    + esc(r.reason()), 290));
        }

        chipRow.revalidate();
        infoRevalidate(nameArea, publicDetailArea);
        revalidate();
        repaint();
    }

    private static void infoRevalidate(JComponent... comps) {
        for (JComponent c : comps) {
            c.revalidate();
        }
    }

    private void handleApprove() {
        int idx = resultTable.getSelectedRow();
        if (idx < 0 || idx >= currentResults.size()) {
            JOptionPane.showMessageDialog(this, "승인할 물품을 목록에서 선택해 주세요.", "안내", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (verifierNoteField.getText().trim().isEmpty()) {
            JOptionPane.showMessageDialog(this, "소유자가 말한 비공개 특징을 먼저 입력해 주세요.", "소유자 확인 필요", JOptionPane.WARNING_MESSAGE);
            return;
        }

        Item selected = currentResults.get(idx).item();
        String ownerStatement = verifierNoteField.getText().trim();
        service.markItemChecking(selected.getId());

        int ans = JOptionPane.showConfirmDialog(this,
                "[" + selected.getTitle() + "] 소유자 확인\n\n"
                        + "현재 보관 장소: " + selected.getStorageLocation().label() + "\n"
                        + "등록된 비공개 특징: " + selected.getSecret() + "\n"
                        + "소유자 진술: " + ownerStatement + "\n\n"
                        + "두 내용이 일치합니까?\n"
                        + "[예] 반환 완료 처리 (이후 검색 결과에서 제외)   [아니요] 보관 중으로 되돌림",
                "관리자 소유자 확인 및 회수 승인", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);

        if (ans == JOptionPane.YES_OPTION) {
            service.approveRecovery(selected.getId());
            verifierNoteField.setText("");
            JOptionPane.showMessageDialog(this, "회수 승인이 완료되었습니다.", "승인 완료", JOptionPane.INFORMATION_MESSAGE);
            onApprovalCompleted.run();
        } else {
            service.cancelChecking(selected.getId());
            JOptionPane.showMessageDialog(this, "소유자 확인이 되지 않아 보관 중 상태로 되돌렸습니다.", "승인 보류", JOptionPane.INFORMATION_MESSAGE);
        }
    }

    private static String floorText(int floor) {
        return floor < 0 ? "지하 " + (-floor) + "층" : floor + "층";
    }

    private static String html(String inner, int width) {
        return "<html><div style='width:" + width + "px'>" + inner + "</div></html>";
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}