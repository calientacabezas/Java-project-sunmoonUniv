package lostfound.ui;

import lostfound.matching.MatchResult;
import lostfound.service.LostFoundService;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.event.AncestorEvent;
import javax.swing.event.AncestorListener;
import java.awt.*;
import java.util.List;

/**
 * 메인 프레임: 상단 헤더(서비스 이름·온라인/오프라인 상태)와 4개 핵심 화면 탭.
 */
public class MainFrame extends JFrame {

    /** 관리자 권한 탭 접속 비밀번호 (환경변수 LF_ADMIN_PASSWORD 미설정 시 기본값 사용) */
    private static final String DEFAULT_ADMIN_PASSWORD = "1234";
    private static final int ADMIN_TAB_INDEX = 3;

    private final LostFoundService service;
    private final JTabbedPane tabbedPane = new JTabbedPane();
    private final Theme.Chip modeChip = Theme.chip("", Theme.NEUTRAL_SOFT, Theme.MUTED);
    private final Theme.RoundButton toggleModeBtn = Theme.ghostButton("");

    private final MatchResultPanel resultPanel;
    private final MatchResultPanel adminPanel;

    public MainFrame(LostFoundService service) {
        this.service = service;

        setTitle("선문 분실물 찾기 - 교내 분실물 회수 지원 시스템");
        setSize(1180, 780);
        setMinimumSize(new Dimension(1024, 680));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        getContentPane().setBackground(Theme.BG);
        setLayout(new BorderLayout());

        add(buildHeader(), BorderLayout.NORTH);

        // 관리자 권한 탭 선택 시 비밀번호 인증을 통과해야만 탭 전환 허용
        tabbedPane.setModel(new DefaultSingleSelectionModel() {
            @Override
            public void setSelectedIndex(int index) {
                if (index == ADMIN_TAB_INDEX && getSelectedIndex() != ADMIN_TAB_INDEX) {
                    if (!authenticateAdmin()) {
                        return;
                    }
                }
                super.setSelectedIndex(index);
            }
        });

        resultPanel = new MatchResultPanel(service, this::reloadAllStoredItems, false);
        adminPanel = new MatchResultPanel(service, this::reloadAllStoredItems, true);
        SearchMatchPanel searchPanel = new SearchMatchPanel(service, (results, query) -> {
            resultPanel.updateResults(results, query);
            adminPanel.updateResults(results, query);
            tabbedPane.setSelectedIndex(2);
        });
        ItemRegisterPanel registerPanel = new ItemRegisterPanel(service, this::reloadAllStoredItems);

        tabbedPane.setFont(Theme.BODY_BOLD);
        tabbedPane.setBackground(Theme.BG);
        tabbedPane.addTab("  습득물 등록  ", registerPanel);
        tabbedPane.addTab("  분실물 찾기  ", searchPanel);
        tabbedPane.addTab("  찾은 결과  ", resultPanel);   // 승인은 관리자 권한 탭에서만
        tabbedPane.addTab("  관리자 권한  ", adminPanel);
        tabbedPane.setSelectedIndex(1);   // 사용자가 가장 많이 쓰는 검색 화면부터

        reloadAllStoredItems();
        add(tabbedPane, BorderLayout.CENTER);
    }

    private static String getAdminPassword() {
        String envPw = System.getenv("LF_ADMIN_PASSWORD");
        return (envPw != null && !envPw.isBlank()) ? envPw.trim() : DEFAULT_ADMIN_PASSWORD;
    }

    /** 관리자 비밀번호 입력 대화상자를 띄우고 일치 여부를 반환한다. */
    private boolean authenticateAdmin() {
        JPasswordField passwordField = new JPasswordField(16);
        passwordField.addAncestorListener(new AncestorListener() {
            @Override
            public void ancestorAdded(AncestorEvent event) {
                SwingUtilities.invokeLater(passwordField::requestFocusInWindow);
            }
            @Override public void ancestorRemoved(AncestorEvent event) {}
            @Override public void ancestorMoved(AncestorEvent event) {}
        });

        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(new JLabel("관리자 권한 탭에 접근하려면 비밀번호를 입력하세요."), BorderLayout.NORTH);
        panel.add(passwordField, BorderLayout.CENTER);

        int option = JOptionPane.showConfirmDialog(
                this,
                panel,
                "관리자 인증",
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE
        );

        if (option != JOptionPane.OK_OPTION) {
            return false;
        }

        String entered = new String(passwordField.getPassword());
        if (getAdminPassword().equals(entered)) {
            return true;
        }

        JOptionPane.showMessageDialog(
                this,
                "비밀번호가 일치하지 않습니다.",
                "인증 실패",
                JOptionPane.ERROR_MESSAGE
        );
        return false;
    }

    private JComponent buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(Color.WHITE);
        header.setBorder(new CompoundBorder(new MatteBorder(0, 0, 1, 0, Theme.BORDER),
                new EmptyBorder(14, 24, 14, 24)));

        // 왼쪽: 로고 + 이름
        JLabel logo = new JLabel(new LogoIcon());
        JLabel name = new JLabel("선문 분실물 찾기");
        name.setFont(Theme.font(Font.BOLD, 18));
        name.setForeground(Theme.TEXT);
        JLabel sub = Theme.muted("LLM과 하이브리드 유사도로 주인을 찾아 드려요");
        JPanel titles = new JPanel(new GridLayout(2, 1));
        titles.setOpaque(false);
        titles.add(name);
        titles.add(sub);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        left.setOpaque(false);
        left.add(logo);
        left.add(titles);

        // 오른쪽: 상태 배지 + 전환 버튼
        toggleModeBtn.setFont(Theme.SMALL);
        toggleModeBtn.addActionListener(e -> {
            service.setForceOfflineOverride(service.isOnlineMode());
            refreshModeLabel();
        });
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 8));
        right.setOpaque(false);
        Theme.Chip storageChip = Theme.chip(service.storageDescription(), Theme.NEUTRAL_SOFT, Theme.TEXT);
        storageChip.setToolTipText("습득물 데이터를 저장하는 곳 (MySQL에 연결할 수 없으면 자동으로 파일에 저장)");
        right.add(storageChip);
        right.add(modeChip);
        right.add(toggleModeBtn);
        refreshModeLabel();

        header.add(left, BorderLayout.WEST);
        header.add(right, BorderLayout.EAST);
        return header;
    }

    private void reloadAllStoredItems() {
        List<MatchResult> allItems = service.listAllMatchable();
        resultPanel.updateResults(allItems);
        adminPanel.updateResults(allItems);
    }

    private void refreshModeLabel() {
        if (service.isOnlineMode()) {
            modeChip.setText("● 온라인 · AI 조건 추출과 의미 보정 사용 중");
            modeChip.setColors(Theme.SUCCESS_SOFT, Theme.SUCCESS);
            toggleModeBtn.setText("오프라인으로 전환 (장애 시연)");
        } else {
            modeChip.setText("● 오프라인 · 규칙 점수로 동작 중");
            modeChip.setColors(Theme.WARNING_SOFT, Theme.WARNING);
            toggleModeBtn.setText("온라인으로 전환");
        }
        modeChip.revalidate();
    }

    /** 파란 둥근 사각형 안에 돋보기 모양을 그린 로고. */
    private static final class LogoIcon implements Icon {
        @Override public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(Theme.PRIMARY);
            g2.fillRoundRect(x, y, 40, 40, 12, 12);
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawOval(x + 10, y + 9, 15, 15);
            g2.drawLine(x + 23, y + 22, x + 30, y + 29);
            g2.dispose();
        }
        @Override public int getIconWidth() { return 40; }
        @Override public int getIconHeight() { return 40; }
    }
}