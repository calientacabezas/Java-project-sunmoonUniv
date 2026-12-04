package lostfound.service;

import lostfound.domain.*;
import lostfound.llm.LlmClient;
import lostfound.matching.*;
import lostfound.parsing.QueryParser;
import lostfound.privacy.PiiMasker;
import lostfound.exception.LostFoundException;
import lostfound.repository.InMemoryLostAlertRepository;
import lostfound.repository.ItemRepository;
import lostfound.repository.LostAlertRepository;
import lostfound.repository.PhotoStorage;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * UI 및 평가 실행기가 호출하는 업무 흐름 서비스 (등록, 마스킹·파싱, 규칙 5개+하이브리드 매칭, 회수 승인).
 */
public class LostFoundService {

    public record ParseOutcome(String maskedText, int maskedCount, SearchQuery query,
                               boolean usedLlm, String errorMessage) {}

    /** 새로 등록된 습득물과 맞은 분실 알림 신청 1건. */
    public record AlertMatch(LostAlert alert, Item item, int score) {}

    /**
     * 신뢰 기준 점수. 1위의 경고 판단 점수(confidenceScore)가 이보다 낮으면 "찾는 물건이 아직 없을 수 있다"고 안내하고,
     * 새 습득물이 분실 알림 신청과 이 점수 이상으로 맞으면 관리자에게 알린다.
     * 근거(평가 검색어 30개, 조건을 정확히 뽑았다고 가정): 정답이 있을 때 1위 점수는 모두 88점 이상,
     * 정답 물건을 뺐을 때 1위 점수는 51~94점(중앙값 71점). 85점이면 정답이 있는 경우 경고 0건,
     * 정답이 없는 경우 30건 중 24건(80%)에서 경고한다. (docs/ALERTS.md)
     */
    public static final int CONFIDENCE_THRESHOLD = 85;

    /** 분실 알림 신청 보관 기간. 지나면 연락처와 함께 신청을 지운다. */
    public static final int ALERT_KEEP_DAYS = 30;

    private static final Pattern PHONE = Pattern.compile("^0\\d{1,2}-?\\d{3,4}-?\\d{4}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final ItemRepository repository;
    private final LlmClient llmClient;
    private final QueryParser llmQueryParser;
    private final QueryParser fallbackQueryParser;
    private final SemanticReRanker semanticReRanker;
    private final List<ScoringRule> scoringRules;
    private final AtomicInteger idSequence = new AtomicInteger(100);
    private final PhotoStorage photoStorage = new PhotoStorage();
    private LostAlertRepository alertRepository = new InMemoryLostAlertRepository();
    private boolean forceOfflineOverride = false;

    public LostFoundService(ItemRepository repository, LlmClient llmClient) {
        this(repository, llmClient, null, null, null, defaultScoringRules());
    }

    public LostFoundService(ItemRepository repository, LlmClient llmClient,
                            QueryParser llmQueryParser, SemanticReRanker semanticReRanker) {
        this(repository, llmClient, llmQueryParser, null, semanticReRanker, defaultScoringRules());
    }

    public LostFoundService(ItemRepository repository, LlmClient llmClient,
                            QueryParser llmQueryParser, QueryParser fallbackQueryParser,
                            SemanticReRanker semanticReRanker, List<ScoringRule> scoringRules) {
        this.repository = repository;
        this.llmClient = llmClient;
        this.llmQueryParser = llmQueryParser;
        this.fallbackQueryParser = (fallbackQueryParser != null)
                ? fallbackQueryParser
                : LostFoundService::defaultKeywordParse;
        this.semanticReRanker = semanticReRanker;
        this.scoringRules = (scoringRules != null && !scoringRules.isEmpty())
                ? List.copyOf(scoringRules)
                : defaultScoringRules();
    }

    private static final java.util.regex.Pattern DORM_DONG = java.util.regex.Pattern.compile("(?<![0-9])(10[1-8])\\s*동");

    /** 글에서 기숙사 동 번호("104동")를 찾는다. 없으면 null. */
    static String dormDong(String text) {
        if (text == null) return null;
        java.util.regex.Matcher m = DORM_DONG.matcher(text);
        return m.find() ? m.group(1) + "동" : null;
    }

    /** 날짜 규칙 배점: 차이(습득일 − 분실일)별 점수. 계획서의 "날짜 오차 계산"을 구현한 부분. */
    public static final int DATE_MAX = 15;

    /**
     * 규칙 6개 기본 구성 (합계 100점):
     * 종류 35, 색상 20(같은 계열 10), 날짜 15(오차 허용), 건물 15(인접 8), 층수 5, 세부특징 10.
     */
    public static List<ScoringRule> defaultScoringRules() {
        return List.of(
                // 1) 종류 규칙 (35점)
                (item, query) -> {
                    if (query.category() == null || query.category() == Category.UNKNOWN) {
                        return new ScoreDetail("종류", 0, 35, false, "종류 미지정(분모 제외)");
                    }
                    if (item.getCategory() == query.category()) {
                        return new ScoreDetail("종류", 35, 35, true, "종류 일치(" + item.getCategory().label() + ") +35");
                    }
                    return new ScoreDetail("종류", 0, 35, true, "종류 불일치 +0");
                },
                // 2) 색상 규칙 (완전 일치 20점, 같은 계열 10점)
                // 여러 색을 말했으면("검정·흰색") 그중 물건 색과 가장 잘 맞는 것으로 채점한다
                (item, query) -> {
                    List<ItemColor> colors = query.colors();
                    if (colors.isEmpty()) {
                        return new ScoreDetail("색상", 0, 20, false, "색상 미지정(분모 제외)");
                    }
                    // 물건도 여러 색일 수 있다(줄무늬 등): 찾는 색 × 물건 색 중 가장 잘 맞는 조합으로 채점
                    List<ItemColor> itemColors = item.colors();
                    for (ItemColor ic : itemColors) {
                        if (colors.contains(ic)) {
                            return new ScoreDetail("색상", 20, 20, true, "색상 완전 일치(" + ic.label() + ") +20");
                        }
                    }
                    for (ItemColor ic : itemColors) {
                        for (ItemColor c : colors) {
                            if (ic.group() != ColorGroup.NONE && ic.group() == c.group()) {
                                return new ScoreDetail("색상", 10, 20, true, "같은 계열 색상(" + ic.label() + ") +10");
                            }
                        }
                    }
                    return new ScoreDetail("색상", 0, 20, true, "색상 불일치 +0");
                },
                // 3) 날짜 규칙 (15점, 오차 허용)
                LostFoundService::scoreDate,
                // 4) 건물 규칙 (동일 건물 15점, 인접 건물 8점)
                (item, query) -> {
                    // 여러 건물을 말했으면("공학관과 본관 사이") 그중 하나와 같으면 일치, 하나라도 옆 건물이면 인접
                    List<Building> buildings = query.buildings();
                    if (buildings.isEmpty()) {
                        return new ScoreDetail("건물", 0, 15, false, "건물 미지정(분모 제외)");
                    }
                    if (buildings.contains(item.getBuilding())) {
                        // 기숙사는 동을 나누지 않으므로, 양쪽 모두 동 번호가 있고 다르면 인접 건물처럼 부분 점수
                        String itemDong = dormDong(item.getTitle() + " " + item.getPublicDetail());
                        String queryDong = dormDong(query.detailText() + " " + query.rawText());
                        if (item.getBuilding() == Building.DORMITORY && itemDong != null && queryDong != null
                                && !itemDong.equals(queryDong)) {
                            return new ScoreDetail("건물", 8, 15, true, "같은 기숙사 다른 동(" + itemDong + ") +8");
                        }
                        String where = item.getBuilding() == Building.DORMITORY && itemDong != null
                                ? "기숙사 " + itemDong : item.getBuilding().label();
                        return new ScoreDetail("건물", 15, 15, true, "건물 일치(" + where + ") +15");
                    }
                    if (buildings.stream().anyMatch(b -> item.getBuilding().isAdjacent(b))) {
                        return new ScoreDetail("건물", 8, 15, true, "인접 건물(" + item.getBuilding().label() + ") +8");
                    }
                    return new ScoreDetail("건물", 0, 15, true, "건물 불일치 +0");
                },
                // 5) 층수 규칙 (5점)
                (item, query) -> {
                    if (query.floor() == null || query.floor() == 0) {
                        return new ScoreDetail("층수", 0, 5, false, "층수 미지정(분모 제외)");
                    }
                    if (item.getFloor() == query.floor()) {
                        String floorStr = Building.floorText(item.getFloor());   // 지하 2층(자연관)까지 표시
                        return new ScoreDetail("층수", 5, 5, true, "층수 일치(" + floorStr + ") +5");
                    }
                    return new ScoreDetail("층수", 0, 5, true, "층수 불일치 +0");
                },
                // 6) 세부 특징 규칙 (Item 하위 클래스 다형성 detailScore: 0~10점)
                (item, query) -> {
                    if (query.detailText() == null || query.detailText().isBlank()) {
                        return new ScoreDetail("세부특징", 0, 10, false, "세부설명 없음(분모 제외)");
                    }
                    int dScore = item.detailScore(query);
                    return new ScoreDetail("세부특징", dScore, 10, true, "세부특징 일치 +" + dScore);
                }
        );
    }

    /**
     * 날짜 규칙. d = 습득일 − 분실일(일).
     * <ul>
     *   <li>d = 0~1: 15점 (잃어버린 날이나 다음 날 주움)</li>
     *   <li>d = −1: 10점 (분실 날짜를 하루 늦게 기억한 경우를 허용)</li>
     *   <li>d = 2~3: 10점, d = 4~7: 5점</li>
     *   <li>d ≤ −2 (잃어버리기 전에 주움) 또는 d ≥ 8: 0점</li>
     * </ul>
     * 분실 날짜를 모르면 비교하지 않는다(분모 제외).
     */
    static ScoreDetail scoreDate(Item item, SearchQuery query) {
        if (query.lostDate() == null || item.getFoundDate() == null) {
            return new ScoreDetail("날짜", 0, DATE_MAX, false, "날짜 미지정(분모 제외)");
        }
        long d = java.time.temporal.ChronoUnit.DAYS.between(query.lostDate(), item.getFoundDate());
        int score;
        String reason;
        if (d >= 0 && d <= 1) {
            score = 15; reason = d == 0 ? "같은 날 습득 +15" : "다음 날 습득 +15";
        } else if (d == -1) {
            score = 10; reason = "분실일 하루 전 습득(날짜 착각 허용) +10";
        } else if (d >= 2 && d <= 3) {
            score = 10; reason = d + "일 뒤 습득 +10";
        } else if (d >= 4 && d <= 7) {
            score = 5; reason = d + "일 뒤 습득 +5";
        } else {
            score = 0; reason = d < 0 ? "분실일보다 " + (-d) + "일 전 습득 +0" : d + "일 뒤 습득 +0";
        }
        return new ScoreDetail("날짜", score, DATE_MAX, true, reason);
    }

    public boolean isOnlineMode() {
        return !forceOfflineOverride && llmClient != null && llmClient.isOnline();
    }

    public void setForceOfflineOverride(boolean offline) {
        this.forceOfflineOverride = offline;
    }

    /** 현재 저장 방식 (화면 상단 표시용). */
    public String storageDescription() {
        return repository.describe();
    }

    public String maskText(String rawInput) {
        return PiiMasker.mask(rawInput == null ? "" : rawInput);
    }

    public String nextItemId() {
        String candidate;
        do {
            candidate = "ITEM-" + idSequence.incrementAndGet();
        } while (repository.findById(candidate).isPresent());
        return candidate;
    }

    /** 분실 알림 신청 저장소를 바꾼다 (시작할 때 RepositoryFactory가 고른 것). 기본값은 메모리 저장. */
    public void useAlertRepository(LostAlertRepository alertRepository) {
        this.alertRepository = alertRepository;
    }

    /**
     * 1. 습득물 등록. 등록한 뒤 대기 중인 분실 알림 신청과 비교해 맞는 신청을 돌려준다
     * (화면은 건수만 알리고, 연락처는 관리자 권한 탭에서만 보여 준다).
     */
    public List<AlertMatch> registerItem(Item item) {
        repository.save(item);
        return matchAlertsFor(item);
    }

    /**
     * 1-1. 사진과 함께 습득물 등록. 사진은 먼저 검사·복사하고, 실패하면 등록하지 않는다 (예외 메시지를 화면에 표시).
     * photoSource가 null이면 사진 없이 등록한다.
     */
    public List<AlertMatch> registerItem(Item item, Path photoSource) {
        if (photoSource != null) {
            item.setPhotoPath(photoStorage.store(item.getId(), photoSource));
        }
        repository.save(item);
        return matchAlertsFor(item);
    }

    // ── 분실 알림 신청 (F9 자동 재매칭, 관리자 알림 방식) ─────────────────────

    /**
     * 검색 결과가 미덥지 않은지: 결과가 없거나 1위 최종 점수가 기준 점수보다 낮으면 true.
     * 조건 없이 전체 목록을 볼 때(점수 근거가 없는 결과)는 판단하지 않는다.
     */
    public static boolean isLowConfidence(List<MatchResult> results) {
        if (results == null || results.isEmpty()) return true;
        MatchResult top = results.get(0);
        if (top.details().isEmpty()) return false;
        return confidenceScore(top) < CONFIDENCE_THRESHOLD;
    }

    /**
     * 경고 판단용 점수. 화면의 최종 점수와 같되 날짜 점수만 뺀다.
     * 습득물은 잃어버린 뒤 몇 주 지나 등록될 수 있어, 날짜가 멀다는 이유만으로 정답에 경고가 뜨지 않게 하려는 것이다
     * (기준 점수를 정한 실험과 알림 매칭도 날짜를 빼고 계산한다). AI 의미 점수가 있으면 같은 비율(0.8 : 0.2)로 섞는다.
     */
    public static int confidenceScore(MatchResult r) {
        int earned = 0;
        int max = 0;
        for (ScoreDetail d : r.details()) {
            if (d.comparable() && !"날짜".equals(d.ruleName())) {
                earned += d.earned();
                max += d.max();
            }
        }
        int ruleNoDate = max == 0 ? 0 : (int) Math.round(earned * 100.0 / max);
        boolean reranked = r.semanticScore() > 0 || r.finalScore() != r.ruleScore();
        return reranked
                ? (int) Math.round(ruleNoDate * LlmSemanticReRanker.RULE_WEIGHT + r.semanticScore() * LlmSemanticReRanker.SEMANTIC_WEIGHT)
                : ruleNoDate;
    }

    /**
     * 분실 알림을 신청한다. 연락처는 개인정보이므로 수집 동의가 있어야 하고, LLM으로는 보내지 않는다.
     * @throws LostFoundException 동의가 없거나, 연락처 형식이 틀리거나, 찾는 물건의 단서가 없을 때
     */
    public LostAlert registerAlert(SearchQuery query, String contact, boolean consent, LocalDate today) {
        if (!consent) {
            throw new LostFoundException("연락처 수집에 동의해야 알림을 신청할 수 있어요.");
        }
        String c = contact == null ? "" : contact.trim();
        if (!PHONE.matcher(c).matches() && !EMAIL.matcher(c).matches()) {
            throw new LostFoundException("연락처는 휴대폰 번호(예: 010-1234-5678)나 이메일 형식으로 입력해 주세요.");
        }
        boolean hasClue = (query.category() != null && query.category() != Category.UNKNOWN)
                || (query.detailText() != null && !query.detailText().isBlank());
        if (!hasClue) {
            throw new LostFoundException("찾는 물건의 종류나 특징이 있어야 알림을 신청할 수 있어요.");
        }
        // 세부 설명은 이미 마스킹된 검색 문장에서 온 것이지만, 한 번 더 가려서 저장한다.
        SearchQuery safe = query.withText(maskText(query.detailText()), maskText(query.rawText()));
        LostAlert alert = LostAlert.fromQuery(nextAlertId(), today, safe, c);
        alertRepository.save(alert);
        return alert;
    }

    /**
     * 새 습득물을 대기 중·매칭된 신청과 비교한다. 검색과 같은 점수 규칙을 쓰되,
     * 습득물은 잃어버린 뒤 며칠~몇 주가 지나 등록될 수 있으므로 날짜 점수는 빼고,
     * 분실일보다 이틀 이상 먼저 주운 물건만 제외한다.
     */
    public List<AlertMatch> matchAlertsFor(Item item) {
        List<AlertMatch> matches = new ArrayList<>();
        if (!item.isMatchable()) return matches;
        for (LostAlert alert : alertRepository.findAll()) {
            LocalDate lost = alert.getLostDate();
            if (lost != null && item.getFoundDate() != null && item.getFoundDate().isBefore(lost.minusDays(1))) {
                continue;
            }
            SearchQuery q = alert.toQuery();
            SearchQuery noDate = q.withoutDate();
            int score = calculateNormalizedRuleScore(evaluateRules(item, noDate));
            if (score >= CONFIDENCE_THRESHOLD) {
                alert.markMatched(item.getId(), score);
                alertRepository.save(alert);
                matches.add(new AlertMatch(alert, item, score));
            }
        }
        return matches;
    }

    /** 관리자 목록: 맞는 물건이 등록된 신청을 먼저, 그 안에서는 최근 신청 순. */
    public List<LostAlert> listAlerts() {
        List<LostAlert> list = new ArrayList<>(alertRepository.findAll());
        list.sort(Comparator.comparing((LostAlert a) -> a.getStatus() != AlertStatus.MATCHED)
                .thenComparing(LostAlert::getCreatedAt, Comparator.reverseOrder())
                .thenComparing(LostAlert::getId));
        return list;
    }

    /** 관리자 목록에서 맞는 습득물 이름을 보여 줄 때 쓴다. */
    public java.util.Optional<Item> findItem(String itemId) {
        return repository.findById(itemId);
    }

    /** 맞는 물건이 등록되어 아직 연락하지 않은 신청 수 (관리자 버튼 표시용). */
    public long countMatchedAlerts() {
        return alertRepository.findAll().stream().filter(a -> a.getStatus() == AlertStatus.MATCHED).count();
    }

    /** 관리자가 연락을 마쳤거나 신청자가 취소함: 연락처를 남기지 않도록 신청을 지운다. */
    public void completeAlert(String alertId) {
        alertRepository.delete(alertId);
    }

    /** 보관 기간(30일)이 지난 신청을 지우고 지운 건수를 돌려준다. 프로그램 시작 때 부른다. */
    public int purgeExpiredAlerts(LocalDate today) {
        int removed = 0;
        for (LostAlert a : alertRepository.findAll()) {
            if (a.getCreatedAt().plusDays(ALERT_KEEP_DAYS).isBefore(today)) {
                alertRepository.delete(a.getId());
                removed++;
            }
        }
        return removed;
    }

    private String nextAlertId() {
        int n = alertRepository.findAll().size();
        String candidate;
        do {
            candidate = "ALERT-" + (++n);
        } while (alertRepository.findById(candidate).isPresent());
        return candidate;
    }

    /** 2. 개인정보 마스킹 후 자연어 → SearchQuery 변환 (온라인 시 LLM API 호출, 장애 시 규칙 파서 자동 폴백) */
    public ParseOutcome parseNaturalQuery(String rawInput) {
        String masked = maskText(rawInput);
        int maskedCount = PiiMasker.countMasked(masked);

        if (isOnlineMode() && llmQueryParser != null) {
            try {
                SearchQuery llmQuery = llmQueryParser.parse(masked);
                return new ParseOutcome(masked, maskedCount, llmQuery, true, "");
            } catch (Exception e) {
                System.err.println("[LLM 경고] API 추출 실패: " + e.getMessage());
                return new ParseOutcome(masked, maskedCount, fallbackQueryParser.parse(masked), false, e.getMessage());
            }
        }
        return new ParseOutcome(masked, maskedCount, fallbackQueryParser.parse(masked), false, "오프라인 모드 상태");
    }

    /** 오프라인/규칙 기반 파서 단독 호출 (AccuracyEvaluator 규칙 기준선용). */
    public SearchQuery parseRuleOnly(String rawInput) {
        String masked = maskText(rawInput);
        return fallbackQueryParser.parse(masked);
    }

    /** 3-A. 규칙 점수 전용 매칭 (반환 완료·기한 만료·폐기 물품 제외). */
    public List<MatchResult> searchRuleOnly(SearchQuery query) {
        List<MatchResult> candidates = new ArrayList<>();

        for (Item item : repository.findAll()) {
            if (!item.isMatchable()) {
                continue;
            }

            List<ScoreDetail> details = evaluateRules(item, query);
            int ruleScore = calculateNormalizedRuleScore(details);
            String reason = buildReasonSummary(details);

            candidates.add(new MatchResult(item, ruleScore, 0, ruleScore, details, reason));
        }

        candidates.sort(MatchResult.RANKING);
        return new ArrayList<>(candidates.subList(0, Math.min(TOP_K, candidates.size())));
    }

    /** 의미 재평가에 보낼 규칙 점수 상위 후보 수. */
    public static final int TOP_K = 10;

    /** 전체 미반환 목록 (조건 없이 보관 중·확인 중 물품 전체, 최근 습득일 순). LLM을 호출하지 않는다. */
    public List<MatchResult> listAllMatchable() {
        List<MatchResult> all = new ArrayList<>();
        for (Item item : repository.findAll()) {
            if (item.isMatchable()) {
                all.add(new MatchResult(item, 0, 0, 0, List.of(), "전체 목록 (검색 조건 없음)"));
            }
        }
        all.sort(MatchResult.RANKING);
        return all;
    }

    /** 3-B. 하이브리드 매칭 (규칙 5개 점수 상위 10개 추출 후 온라인 시 SemanticReRanker 재정렬). */
    public List<MatchResult> searchMatches(SearchQuery query) {
        List<MatchResult> top10 = searchRuleOnly(query);

        if (isOnlineMode() && semanticReRanker != null && !top10.isEmpty()) {
            String safeRawText = maskText(query.rawText());
            return semanticReRanker.rerank(safeRawText, top10);
        }
        return top10;
    }

    /** 4. 소유자 확인 중 전환 (ClaimService 연계용) */
    public void markItemChecking(String itemId) {
        repository.findById(itemId).ifPresent(item -> {
            item.markChecking();
            repository.save(item);
        });
    }

    /** 4-1. 소유자 확인 실패·취소 시 다시 보관 중으로 되돌림 (확인 중 상태로 남지 않도록). */
    public void cancelChecking(String itemId) {
        repository.findById(itemId).ifPresent(item -> {
            if (item.getStatus() == ItemStatus.CHECKING) {
                item.setStatus(ItemStatus.STORED);
                repository.save(item);
            }
        });
    }

    /** 5. 관리자 최종 회수 승인 (상태를 RETURNED로 전환) */
    public void approveRecovery(String itemId) {
        repository.findById(itemId).ifPresent(item -> {
            item.markReturned();
            repository.save(item);
        });
    }

    private List<ScoreDetail> evaluateRules(Item item, SearchQuery query) {
        List<ScoreDetail> list = new ArrayList<>(scoringRules.size());
        for (ScoringRule rule : scoringRules) {
            list.add(rule.evaluate(item, query));
        }
        return list;
    }

    private int calculateNormalizedRuleScore(List<ScoreDetail> details) {
        int earnedSum = 0;
        int maxSum = 0;
        for (ScoreDetail d : details) {
            if (d.comparable()) {
                earnedSum += d.earned();
                maxSum += d.max();
            }
        }
        if (maxSum == 0) return 0;
        return (int) Math.round((earnedSum * 100.0) / maxSum);
    }

    private String buildReasonSummary(List<ScoreDetail> details) {
        List<String> positive = new ArrayList<>();
        for (ScoreDetail d : details) {
            if (d.comparable() && d.earned() > 0) {
                positive.add(d.reason());
            }
        }
        if (positive.isEmpty()) {
            return "일치 항목 적음 (기타 조건 검토 필요)";
        }
        return String.join(", ", positive);
    }

    /** 오프라인 파서의 색상 단어 표 (순서 = 우선순위). */
    private static final Map<ItemColor, List<String>> OFFLINE_COLOR_WORDS = orderedMap(
            Map.entry(ItemColor.WHITE, List.of("흰", "하얀", "화이트")),
            Map.entry(ItemColor.BLACK, List.of("검정", "검은", "블랙")),
            Map.entry(ItemColor.GRAY, List.of("회색", "그레이")),
            Map.entry(ItemColor.SILVER, List.of("은색", "실버")),
            Map.entry(ItemColor.RED, List.of("빨강", "빨간", "레드")),
            Map.entry(ItemColor.PINK, List.of("분홍", "핑크")),
            Map.entry(ItemColor.ORANGE, List.of("주황", "오렌지")),
            Map.entry(ItemColor.YELLOW, List.of("노랑", "노란", "옐로우")),
            Map.entry(ItemColor.BLUE, List.of("파랑", "파란", "블루")),
            Map.entry(ItemColor.NAVY, List.of("남색", "네이비")),
            Map.entry(ItemColor.GREEN, List.of("초록", "녹색", "그린")),
            Map.entry(ItemColor.PURPLE, List.of("보라", "퍼플")),
            Map.entry(ItemColor.BROWN, List.of("갈색", "브라운")),
            Map.entry(ItemColor.BEIGE, List.of("베이지", "아이보리")));

    /** 오프라인 파서의 건물 단어 표 (긴 이름·약칭 포함). */
    private static final Map<Building, List<String>> OFFLINE_BUILDING_WORDS = orderedMap(
            Map.entry(Building.ENGINEERING, List.of("공대", "공학관")),
            Map.entry(Building.LIBRARY, List.of("중앙도서관", "도서관")),
            Map.entry(Building.STUDENT_HALL, List.of("학생회관", "학관")),
            Map.entry(Building.MAIN_HALL, List.of("본관")),
            Map.entry(Building.HUMANITIES, List.of("인문외국관", "인문관", "인문대")),
            Map.entry(Building.NATURAL_SCIENCE, List.of("자연과학관", "자연관", "자연대")),
            Map.entry(Building.WONHWA, List.of("원화관")),
            Map.entry(Building.SPORTS_SCIENCE, List.of("스포츠과학관", "스과관")),
            Map.entry(Building.GYMNASIUM, List.of("체육관")),
            Map.entry(Building.INDUSTRY_ACADEMY, List.of("산학협력관", "산학관")),
            Map.entry(Building.ORANGE_CAFETERIA, List.of("오렌지식당", "오렌지 식당")),
            Map.entry(Building.DORMITORY, List.of("기숙사", "생활관", "성화학숙")),
            Map.entry(Building.HEALTH_MEDICAL, List.of("보건의료관", "평생교육원", "보건관")),
            Map.entry(Building.SHUTTLE_BUS_STOP, List.of("셔틀버스정류장", "셔틀버스", "셔틀", "정류장")),
            Map.entry(Building.EAST_GATE, List.of("동문")),
            Map.entry(Building.WEST_GATE, List.of("서문")));

    @SafeVarargs
    private static <K> Map<K, List<String>> orderedMap(Map.Entry<K, List<String>>... entries) {
        Map<K, List<String>> m = new java.util.LinkedHashMap<>();
        for (Map.Entry<K, List<String>> e : entries) m.put(e.getKey(), e.getValue());
        return m;
    }

    /**
     * 글에서 단어가 처음 나오는 위치 순서대로 값을 모은다.
     * 긴 단어부터 찾고 찾은 자리는 지워서, "공학관" 속 "학관"이나 "스포츠과학관" 속 "학관"이 따로 잡히지 않게 한다.
     */
    private static <K> List<K> findInOrder(String text, Map<K, List<String>> words) {
        record WordKey<T>(String word, T target) {}
        List<WordKey<K>> all = new ArrayList<>();
        for (var entry : words.entrySet()) {
            for (String w : entry.getValue()) {
                all.add(new WordKey<>(w, entry.getKey()));
            }
        }
        all.sort((x, y) -> y.word().length() - x.word().length());
        StringBuilder rest = new StringBuilder(text);
        java.util.TreeMap<Integer, K> byPosition = new java.util.TreeMap<>();
        for (WordKey<K> item : all) {
            String w = item.word();
            int at = rest.indexOf(w);
            while (at >= 0) {
                if (!byPosition.containsValue(item.target())) {
                    byPosition.put(at, item.target());
                }
                for (int i = at; i < at + w.length(); i++) {
                    rest.setCharAt(i, ' ');
                }
                at = rest.indexOf(w, at + w.length());
            }
        }
        return new ArrayList<>(byPosition.values());
    }

    /** 오프라인 및 규칙 기준선용 기본 키워드 파서 (KeywordQueryParser 미주입 시 동작). */
    private static SearchQuery defaultKeywordParse(String maskedText) {
        String text = (maskedText == null) ? "" : maskedText;

        Category cat = Category.UNKNOWN;
        if (text.contains("버즈") || text.contains("에어팟") || text.contains("노트북")
                || text.contains("충전기") || text.contains("폰") || text.contains("아이패드") || text.contains("갤럭시")) {
            cat = Category.ELECTRONICS;
        } else if (text.contains("지갑") || text.contains("학생증") || text.contains("카드") || text.contains("신분증")) {
            cat = Category.WALLET_CARD;
        } else if (text.contains("가방") || text.contains("백팩") || text.contains("옷")
                || text.contains("패딩") || text.contains("후드") || text.contains("자켓") || text.contains("에코백")) {
            cat = Category.BAG_CLOTHING;
        } else if (text.contains("우산") || text.contains("책") || text.contains("텀블러") || text.contains("열쇠")) {
            cat = Category.GENERAL;
        }

        // 여러 건물·색을 말할 수 있으므로("공학관과 본관 사이", "검정 흰색 줄무늬") 나온 순서대로 모두 모은다.
        // 건물 이름 속 색 이름("오렌지식당")이 색상으로 잡히지 않게, 건물을 먼저 찾고 그 이름을 지운 뒤 색을 찾는다.
        List<Building> buildings = findInOrder(text, OFFLINE_BUILDING_WORDS);
        if (text.matches("(?s).*(?<![0-9])10[1-8]\\s*동.*") && !buildings.contains(Building.DORMITORY)) {
            buildings.add(Building.DORMITORY);   // 기숙사 101~108동
        }
        String colorText = text;
        for (List<String> words : OFFLINE_BUILDING_WORDS.values()) {
            for (String w : words) colorText = colorText.replace(w, " ");
        }
        List<ItemColor> colors = findInOrder(colorText, OFFLINE_COLOR_WORDS);

        // "32층"이 "2층"으로 잘못 읽히지 않도록 앞에 숫자가 없는 한 자리 층만 인정한다
        Integer floor = null;
        java.util.regex.Matcher fm = java.util.regex.Pattern.compile("(지하\\s*)?(?<![0-9])(1[0-4]|[1-9])\\s*층").matcher(text);
        if (fm.find()) {
            int f = Integer.parseInt(fm.group(2));
            floor = fm.group(1) != null ? (f <= 2 ? -f : null) : f;   // 지하는 2층까지 (자연관)
        }

        LocalDate date = null;
        if (text.contains("오늘")) date = LocalDate.now();
        else if (text.contains("어제")) date = LocalDate.now().minusDays(1);
        else if (text.contains("그제") || text.contains("그저께")) date = LocalDate.now().minusDays(2);

        return SearchQuery.of(cat, colors, date, buildings, floor, text, text);
    }
}