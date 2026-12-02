package lostfound.ui;

import lostfound.domain.Building;
import lostfound.domain.Category;
import lostfound.domain.ItemColor;
import lostfound.domain.LostAlert;
import lostfound.exception.LostFoundException;
import lostfound.matching.SearchQuery;
import lostfound.service.LostFoundService;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * 분실 알림 신청 창. 방금 검색한 조건을 미리 채워 두고, 신청자가 직접 고칠 수 있게 한다.
 * 조건은 매칭 점수 규칙에 그대로 쓰이므로 자유 글이 아니라 검색 화면과 같은 선택 항목으로 받는다.
 * 맞는 습득물이 등록되면 관리자 권한 탭에 표시되고, 관리자가 이 연락처로 연락한다.
 */
public class AlertRequestDialog extends JDialog {

    private static final Integer[] FLOOR_OPTIONS = {0, 1, 2, 3, 4, 5, 6, 7, -1};

    private final JComboBox<Category> categoryBox = new JComboBox<>(Category.values());
    private final JComboBox<ItemColor> colorBox = new JComboBox<>(ItemColor.values());
    private final JComboBox<Building> buildingBox = new JComboBox<>(Building.values());
    private final JComboBox<Integer> floorBox = new JComboBox<>(FLOOR_OPTIONS);
    private final JTextField lostDateField = new JTextField();
    private final JTextField detailField = new JTextField();
    private final JTextField contactField = new JTextField();
    private final JCheckBox consentCheck = new JCheckBox(
            "<html><div style='width:440px'>연락처 수집에 동의합니다. 연락처는 맞는 물건이 들어왔을 때 관리자가 연락하는 데만 쓰고, "
                    + "연락을 마치거나 " + LostFoundService.ALERT_KEEP_DAYS + "일이 지나면 지웁니다.</div></html>");
    private final JLabel errorLabel = new JLabel(" ");

    private AlertRequestDialog(Window owner, LostFoundService service, SearchQuery query) {
        super(owner, "분실 알림 신청", ModalityType.APPLICATION_MODAL);

        // 찾은 결과·검색 화면과 같은 구성: 회색 배경 위에 제목, 흰 카드 두 장(찾는 물건, 연락처), 오른쪽 아래 버튼
        JLabel title = new JLabel("새 물건이 들어오면 알려 드릴게요");
        title.setFont(Theme.HEADLINE);
        title.setForeground(Theme.TEXT);
        JLabel guide = Theme.muted("아래 조건과 맞는 습득물이 등록되면 관리자 화면에 알림이 뜨고, 관리자가 남겨 주신 연락처로 연락드립니다.");
        JPanel heading = new JPanel(new BorderLayout(0, 4));
        heading.setOpaque(false);
        heading.add(title, BorderLayout.NORTH);
        heading.add(guide, BorderLayout.CENTER);

        JPanel condBody = new JPanel(new BorderLayout(0, 8));
        condBody.setOpaque(false);
        condBody.add(Theme.muted("틀린 부분은 고쳐 주세요. 모르는 항목은 '모름'으로 두면 비교에서 빠집니다."), BorderLayout.NORTH);
        condBody.add(buildConditionForm(query), BorderLayout.CENTER);
        JPanel condCard = Theme.card("찾는 물건", condBody);

        JPanel contactBody = new JPanel(new GridBagLayout());
        contactBody.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0; g.fill = GridBagConstraints.HORIZONTAL; g.weightx = 1; g.insets = new Insets(0, 0, 8, 0);
        contactField.putClientProperty("JTextField.placeholderText", "예: 010-1234-5678");
        g.gridy = 0; contactBody.add(Theme.label("휴대폰 번호 또는 이메일"), g);
        g.gridy = 1; contactBody.add(contactField, g);
        consentCheck.setOpaque(false);
        consentCheck.setFont(Theme.SMALL);
        consentCheck.setForeground(Theme.MUTED);
        g.gridy = 2; contactBody.add(consentCheck, g);
        errorLabel.setFont(Theme.SMALL);
        errorLabel.setForeground(Theme.DANGER);
        g.gridy = 3; g.insets = new Insets(0, 0, 0, 0); contactBody.add(errorLabel, g);
        JPanel contactCard = Theme.card("연락처", contactBody);

        Theme.RoundButton cancel = Theme.ghostButton("취소");
        Theme.RoundButton submit = Theme.primaryButton("알림 신청");
        cancel.addActionListener(e -> dispose());
        submit.addActionListener(e -> {
            try {
                LostAlert alert = service.registerAlert(editedQuery(query), contactField.getText(),
                        consentCheck.isSelected(), LocalDate.now());
                dispose();
                JOptionPane.showMessageDialog(owner,
                        "알림 신청이 접수되었습니다. (신청 번호 " + alert.getId() + ")\n"
                                + "맞는 물건이 등록되면 관리자가 연락드립니다.",
                        "신청 완료", JOptionPane.INFORMATION_MESSAGE);
            } catch (LostFoundException ex) {
                errorLabel.setText("<html><div style='width:420px'>" + ex.getMessage() + "</div></html>");
                pack();
            }
        });
        contactField.addActionListener(e -> submit.doClick());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        buttons.add(cancel);
        buttons.add(submit);

        JPanel cards = new JPanel(new BorderLayout(0, 12));
        cards.setOpaque(false);
        cards.add(condCard, BorderLayout.NORTH);
        cards.add(contactCard, BorderLayout.CENTER);

        JPanel body = new JPanel(new BorderLayout(0, 16));
        body.setBackground(Theme.BG);
        body.setBorder(new EmptyBorder(20, 24, 20, 24));
        body.add(heading, BorderLayout.NORTH);
        body.add(cards, BorderLayout.CENTER);
        body.add(buttons, BorderLayout.SOUTH);

        setContentPane(body);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        pack();
        setMinimumSize(new Dimension(620, getHeight()));
        setLocationRelativeTo(owner);
    }

    /** 검색 조건을 미리 채운 선택 항목들 (검색 화면의 조건 확인과 같은 구성). */
    private JComponent buildConditionForm(SearchQuery q) {
        label(categoryBox, v -> ((Category) v).label());
        label(colorBox, v -> ((ItemColor) v).label());
        label(buildingBox, v -> ((Building) v).label());
        label(floorBox, v -> { int f = (Integer) v; return f == 0 ? "모름" : f == -1 ? "지하 1층" : f + "층"; });
        categoryBox.setSelectedItem(q.category() == null ? Category.UNKNOWN : q.category());
        colorBox.setSelectedItem(q.color() == null ? ItemColor.UNKNOWN : q.color());
        buildingBox.setSelectedItem(q.building() == null ? Building.UNKNOWN : q.building());
        floorBox.setSelectedItem(q.floor() == null ? 0 : q.floor());
        lostDateField.setText(q.lostDate() == null ? "" : q.lostDate().toString());
        lostDateField.putClientProperty("JTextField.placeholderText", "YYYY-MM-DD (모르면 비워 두기)");
        detailField.setText(q.detailText() == null ? "" : q.detailText());
        detailField.putClientProperty("JTextField.placeholderText", "예: 스탠리 텀블러, 바닥에 스티커");

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(3, 4, 3, 4);
        addPair(form, c, 0, "종류", categoryBox, "색상", colorBox);
        addPair(form, c, 1, "건물", buildingBox, "층", floorBox);
        addPair(form, c, 2, "분실일", lostDateField, "특징", detailField);
        return form;
    }

    private static void addPair(JPanel p, GridBagConstraints c, int row, String l1, JComponent f1, String l2, JComponent f2) {
        c.gridy = row;
        c.gridx = 0; c.weightx = 0; p.add(Theme.label(l1), c);
        c.gridx = 1; c.weightx = 0.5; p.add(f1, c);
        c.gridx = 2; c.weightx = 0; p.add(Theme.label(l2), c);
        c.gridx = 3; c.weightx = 0.5; p.add(f2, c);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void label(JComboBox box, java.util.function.Function<Object, String> text) {
        box.setRenderer((list, val, idx, sel, focus) -> new DefaultListCellRenderer()
                .getListCellRendererComponent(list, val == null ? "" : text.apply(val), idx, sel, focus));
    }

    /** 신청자가 고친 조건. 날짜 형식이 틀리면 안내 문구와 함께 예외를 던진다. */
    private SearchQuery editedQuery(SearchQuery original) {
        LocalDate lostDate = null;
        String d = lostDateField.getText().trim();
        if (!d.isEmpty()) {
            try {
                lostDate = LocalDate.parse(d);
            } catch (DateTimeParseException e) {
                throw new LostFoundException("분실일은 2026-11-25처럼 입력하거나 비워 두세요.");
            }
        }
        Integer floor = (Integer) floorBox.getSelectedItem();
        return new SearchQuery((Category) categoryBox.getSelectedItem(), (ItemColor) colorBox.getSelectedItem(),
                lostDate, (Building) buildingBox.getSelectedItem(), (floor == null || floor == 0) ? null : floor,
                detailField.getText().trim(), original.rawText());
    }

    /** 검색 조건을 사람이 읽는 한 줄로 ("모름"은 뺀다). */
    static String conditionText(SearchQuery q) {
        return LostAlert.fromQuery("미리보기", LocalDate.now(), q, "-").conditionSummary();
    }

    public static void open(Component parent, LostFoundService service, SearchQuery query) {
        if (query == null || query.category() == null) return;
        Window owner = SwingUtilities.getWindowAncestor(parent);
        new AlertRequestDialog(owner, service, query).setVisible(true);
    }

    /** 신청 가능한 검색인지 (종류나 특징 중 하나는 있어야 함). */
    static boolean canRequest(SearchQuery q) {
        return q != null && ((q.category() != null && q.category() != Category.UNKNOWN)
                || (q.detailText() != null && !q.detailText().isBlank()));
    }
}
