package dev.yggdrasil.core.bdd;

import dev.yggdrasil.core.engine.CompiledRevision;
import dev.yggdrasil.core.engine.EvaluationOptions;
import dev.yggdrasil.core.engine.EvaluationResult;
import dev.yggdrasil.core.engine.RuleEngine;
import dev.yggdrasil.core.engine.TraceLevel;
import dev.yggdrasil.core.governance.PromotionResult;
import dev.yggdrasil.core.governance.RevisionGovernanceException;
import dev.yggdrasil.core.governance.RevisionManager;
import dev.yggdrasil.core.masterdata.InMemoryListProvider;
import dev.yggdrasil.core.masterdata.ReferenceList;
import dev.yggdrasil.core.model.AttributeDefinition;
import dev.yggdrasil.core.model.AttributeType;
import dev.yggdrasil.core.model.ConditionGroup;
import dev.yggdrasil.core.model.ConditionLeaf;
import dev.yggdrasil.core.model.DecisionDefinition;
import dev.yggdrasil.core.model.ExecutionStrategy;
import dev.yggdrasil.core.model.FinalRule;
import dev.yggdrasil.core.model.ModelRevision;
import dev.yggdrasil.core.model.operator.CollectionOperator;
import dev.yggdrasil.core.model.operator.ComparisonOperator;
import dev.yggdrasil.core.model.operator.NetworkGeolocationOperator;
import dev.yggdrasil.core.model.operator.TemporalOperator;
import dev.yggdrasil.core.model.operator.TextOperator;
import dev.yggdrasil.core.model.RevisionStatus;
import dev.yggdrasil.core.model.Rule;
import dev.yggdrasil.core.model.ScoreMode;
import dev.yggdrasil.core.profiling.CounterAggregation;
import dev.yggdrasil.core.profiling.CounterDefinition;
import dev.yggdrasil.core.profiling.EventPage;
import dev.yggdrasil.core.profiling.EventQuery;
import dev.yggdrasil.core.profiling.EventRecord;
import dev.yggdrasil.core.profiling.EventSearchService;
import dev.yggdrasil.core.profiling.InMemoryEventStore;
import dev.yggdrasil.core.profiling.PrecedentDefinition;
import dev.yggdrasil.core.profiling.SearchAggregation;
import dev.yggdrasil.core.profiling.SortDirection;
import dev.yggdrasil.core.serialization.ModelSerializer;
import dev.yggdrasil.core.simulation.SimulationConfig;
import dev.yggdrasil.core.simulation.SimulationEngine;
import dev.yggdrasil.core.simulation.SimulationReport;
import dev.yggdrasil.core.validation.ModelRevisionValidator;
import dev.yggdrasil.core.validation.ValidationResult;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.ParameterType;
import io.cucumber.java.pt.Dado;
import io.cucumber.java.pt.E;
import io.cucumber.java.pt.Então;
import io.cucumber.java.pt.Quando;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class YggdrasilStepDefinitions {

    @ParameterType("-?\\d+(?:[.,]\\d+)?")
    public double decimal(String raw) {
        return Double.parseDouble(raw.replace(',', '.'));
    }

    private final InMemoryListProvider listProvider = new InMemoryListProvider();
    private final InMemoryEventStore eventStore = InMemoryEventStore.unbounded();
    private final RuleEngine engine = RuleEngine.builder()
        .listProvider(listProvider)
        .eventStore(eventStore)
        .build();
    private final RevisionManager revisionManager = new RevisionManager();
    private final ModelRevisionValidator validator = new ModelRevisionValidator();
    private final ModelSerializer serializer = new ModelSerializer();

    private ModelRevision activeModel;
    private CompiledRevision compiledModel;
    private ModelRevision reconstructedModel;
    private ModelRevision championModel;
    private ModelRevision challengerModel;
    private PromotionResult promotionResult;
    private EvaluationResult lastResult;
    private SimulationReport lastReport;
    private List<SimulationReport> lastMultiReports;
    private EventPage lastSearchPage;

    // -------------------------------------------------------------------------
    // Fraude em pagamentos
    // -------------------------------------------------------------------------

    @Dado("que o modelo de prevenção a fraude do mandator {string} está carregado e compilado")
    public void carregarModeloFraude(String mandatorId) {
        activeModel = buildFraudModel(mandatorId);
        ValidationResult validation = validator.validate(activeModel);
        assertTrue(validation.isValid(), () -> "Fraud model should be valid: " + validation.errors());
        compiledModel = engine.compile(activeModel);
    }

    @E("que as listas masterdata padrão de fraude estão configuradas para {string}")
    public void configurarListasMasterdata(String mandatorId) {
        listProvider
            .register(ReferenceList.of(mandatorId, "high_risk_bins", "411111", "550000"))
            .register(ReferenceList.caseInsensitive(null, "sanctioned_countries", "KP", "IR"));
    }

    @Quando("avalio a transação {string} em {string} com os fatos:")
    public void avaliarTransacao(String eventId, String isoTimestamp, DataTable table) {
        EventRecord event = EventRecord.of(
            eventId,
            activeModel.mandatorId(),
            Instant.parse(isoTimestamp),
            parseFactsTable(table)
        );
        lastResult = engine.evaluate(compiledModel, event);
    }

    @Quando("avalio a transação {string} em {string} com nível de trace {string} e fatos:")
    public void avaliarTransacaoComTrace(String eventId, String isoTimestamp, String traceLevelStr, DataTable table) {
        EventRecord event = EventRecord.of(
            eventId,
            activeModel.mandatorId(),
            Instant.parse(isoTimestamp),
            parseFactsTable(table)
        );
        TraceLevel traceLevel = TraceLevel.valueOf(traceLevelStr);
        lastResult = engine.evaluate(compiledModel, event, new EvaluationOptions(true, traceLevel));
    }

    @Então("a decisão deve ser {string}")
    public void verificarDecisao(String expectedDecision) {
        assertNotNull(lastResult, "EvaluationResult must not be null");
        assertEquals(expectedDecision, lastResult.decision());
    }

    @E("o score final deve ser {decimal}")
    public void verificarScore(double expectedScore) {
        assertEquals(expectedScore, lastResult.score(), 0.0001);
    }

    @E("nenhum motivo de risco deve ser registrado")
    public void verificarSemMotivos() {
        assertTrue(lastResult.reasonCodes().isEmpty(), () -> "Expected no reason codes, got: " + lastResult.reasonCodes());
    }

    @E("os motivos devem conter {string} e {string}")
    public void verificarDoisMotivos(String code1, String code2) {
        assertTrue(lastResult.reasonCodes().contains(code1), () -> "Missing reason code " + code1 + " in " + lastResult.reasonCodes());
        assertTrue(lastResult.reasonCodes().contains(code2), () -> "Missing reason code " + code2 + " in " + lastResult.reasonCodes());
    }

    @E("a regra final disparada deve ser {string}")
    public void verificarRegraFinal(String expectedFinalRuleId) {
        assertNotNull(lastResult.matchedFinalRule(), "Expected a matched FinalRule");
        assertEquals(expectedFinalRuleId, lastResult.matchedFinalRule().ruleId());
    }

    @E("o atributo derivado {string} deve ser {long}")
    public void verificarAtributoDerivadoLong(String name, long expected) {
        Object actual = lastResult.derivedAttributes().get(name);
        assertNotNull(actual, "Missing derived attribute: " + name);
        assertEquals(expected, ((Number) actual).longValue());
    }

    @E("o atributo derivado {string} deve ser {string}")
    public void verificarAtributoDerivadoString(String name, String expected) {
        assertEquals(expected, lastResult.derivedAttributes().get(name));
    }

    @E("a quantidade de traces de regras deve ser {int}")
    public void verificarQuantidadeTraces(int expectedCount) {
        assertEquals(expectedCount, lastResult.ruleTraces().size());
    }

    @E("a regra em modo shadow {string} deve ter disparado")
    public void verificarRegraShadowDisparada(String ruleId) {
        assertTrue(
            lastResult.shadowMatchedRules().stream().anyMatch(r -> r.ruleId().equals(ruleId)),
            () -> "Expected shadow rule " + ruleId + " to match, got: " + lastResult.shadowMatchedRules()
        );
    }

    // -------------------------------------------------------------------------
    // Governança Champion/Challenger e Simulação
    // -------------------------------------------------------------------------

    @Dado("que existe um modelo Champion {string} versão {int} para o mandator {string} bloqueando valores a partir de {int}")
    public void criarChampionSimples(String id, int version, String mandatorId, int threshold) {
        championModel = buildThresholdModel(id, mandatorId, version, RevisionStatus.CHAMPION, threshold);
    }

    @E("existe um Challenger {string} versão {int} bloqueando valores a partir de {int}")
    public void criarChallengerSimples(String id, int version, int threshold) {
        challengerModel = buildThresholdModel(id, championModel.mandatorId(), version, RevisionStatus.CHALLENGER, threshold);
    }

    @Então("tentar editar diretamente o Champion deve ser recusado por governança")
    public void verificarChampionImutavel() {
        assertThrows(RevisionGovernanceException.class, () -> revisionManager.assertEditable(championModel));
    }

    @Quando("clono o Champion para um Challenger {string} versão {int} ajustando o limite de bloqueio para {int}")
    public void clonarChampionParaChallenger(String newId, int newVersion, int newThreshold) {
        ModelRevision cloned = revisionManager.createChallengerFrom(championModel, newId, newVersion);
        revisionManager.assertEditable(cloned);
        challengerModel = buildThresholdModel(cloned.id(), cloned.mandatorId(), cloned.version(), RevisionStatus.CHALLENGER, newThreshold);
    }

    @E("promovo o Challenger {string} substituindo o Champion atual")
    public void promoverChallenger(String challengerId) {
        assertEquals(challengerId, challengerModel.id());
        promotionResult = revisionManager.promoteChallenger(challengerModel, championModel);
    }

    @Então("o novo Champion deve ser {string} com status {string}")
    public void verificarNovoChampion(String expectedId, String expectedStatus) {
        assertEquals(expectedId, promotionResult.newChampion().id());
        assertEquals(RevisionStatus.valueOf(expectedStatus), promotionResult.newChampion().status());
    }

    @E("o modelo anterior {string} deve ficar com status {string}")
    public void verificarChampionArquivado(String expectedId, String expectedStatus) {
        assertEquals(expectedId, promotionResult.archivedChampion().id());
        assertEquals(RevisionStatus.valueOf(expectedStatus), promotionResult.archivedChampion().status());
    }

    @Quando("executo a simulação de fraude sobre as transações históricas:")
    public void executarSimulacao(DataTable table) {
        List<EventRecord> history = new ArrayList<>();
        for (Map<String, String> row : table.asMaps()) {
            history.add(EventRecord.labeled(
                row.get("eventId"),
                championModel.mandatorId(),
                Instant.parse(row.get("timestamp")),
                Map.of("amount", new BigDecimal(row.get("amount"))),
                row.get("label")
            ));
        }
        SimulationEngine simEngine = new SimulationEngine(engine);
        lastReport = simEngine.simulate(championModel, challengerModel, history, SimulationConfig.fraudDefaults());
    }

    @Então("a simulação deve processar {int} eventos com {long} decisões alteradas")
    public void verificarResumoSimulacao(int totalEvents, long changedCount) {
        assertEquals(totalEvents, lastReport.totalEvents());
        assertEquals(changedCount, lastReport.changedEventCount());
    }

    @E("a transição de decisão de {string} para {string} deve ocorrer {long} vezes")
    public void verificarTransicao(String from, String to, long expectedCount) {
        assertEquals(expectedCount, lastReport.decisionTransitions().get(from).get(to));
    }

    @E("o Champion deve ter catch rate de {decimal} e false positive rate de {decimal}")
    public void verificarMetricasChampion(double catchRate, double fpr) {
        assertEquals(catchRate, lastReport.champion().confusionMetrics().catchRate(), 0.0001);
        assertEquals(fpr, lastReport.champion().confusionMetrics().falsePositiveRate(), 0.0001);
    }

    @E("o Challenger deve ter catch rate de {decimal} e false positive rate de {decimal}")
    public void verificarMetricasChallenger(double catchRate, double fpr) {
        assertEquals(catchRate, lastReport.challenger().confusionMetrics().catchRate(), 0.0001);
        assertEquals(fpr, lastReport.challenger().confusionMetrics().falsePositiveRate(), 0.0001);
    }

    @E("o EventStore de produção do mandator {string} deve permanecer com {int} eventos")
    public void verificarStoreProducaoIsolado(String mandatorId, int expectedSize) {
        assertEquals(expectedSize, eventStore.size(mandatorId));
    }

    // -------------------------------------------------------------------------
    // KYC, operadores avançados e serialização JSON
    // -------------------------------------------------------------------------

    @Dado("que existe um modelo de KYC para o mandator {string}")
    public void criarModeloKyc(String mandatorId) {
        activeModel = ModelRevision.builder(mandatorId, "kyc.screening", "KYC Screening")
            .status(RevisionStatus.CHAMPION)
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .rules(List.of(
                Rule.builder("sanctions-fuzzy", "Fuzzy Sanctions Name Match")
                    .priority(100)
                    .condition(ConditionLeaf.of("fullName", TextOperator.FUZZY_MATCH, Map.of("target", "John Doe", "minSimilarity", 0.75)))
                    .score(50)
                    .reasonCodes("SANCTIONS_FUZZY_HIT")
                    .build(),
                Rule.builder("high-risk-tags", "High Risk Customer Tags")
                    .priority(90)
                    .condition(ConditionGroup.and(
                        ConditionLeaf.of("tags", CollectionOperator.CONTAINS_ANY, List.of("CRYPTO", "GAMBLING")),
                        ConditionLeaf.of("email", TextOperator.ENDS_WITH_IGNORE_CASE, "@empresa.com")
                    ))
                    .score(30)
                    .reasonCodes("HIGH_RISK_TAG")
                    .build(),
                Rule.builder("invalid-doc", "Invalid CPF Format")
                    .priority(80)
                    .condition(ConditionLeaf.of("document", TextOperator.NOT_MATCHES_REGEX, "^\\d{11}$"))
                    .score(60)
                    .reasonCodes("INVALID_DOCUMENT")
                    .build()
            ))
            .finalRules(List.of(
                FinalRule.builder("kyc-review", "Manual KYC Review")
                    .priority(100)
                    .condition(ConditionLeaf.of("_score", ComparisonOperator.GREATER_THAN_OR_EQUALS, 50))
                    .decision("REVIEW")
                    .build()
            ))
            .build();

        ValidationResult validation = validator.validate(activeModel);
        assertTrue(validation.isValid(), () -> "KYC model should be valid: " + validation.errors());
        compiledModel = engine.compile(activeModel);
    }

    @Quando("avalio o cadastro {string} com os fatos:")
    public void avaliarCadastro(String eventId, DataTable table) {
        Map<String, Object> facts = parseFactsTable(table);
        if (facts.get("tags") instanceof String rawTags) {
            facts.put("tags", Arrays.stream(rawTags.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList());
        }
        EventRecord event = EventRecord.of(eventId, activeModel.mandatorId(), Instant.parse("2026-12-14T10:00:00Z"), facts);
        lastResult = engine.evaluate(compiledModel, event);
    }

    @Quando("serializo o modelo para JSON e o reconstruo a partir do JSON")
    public void roundTripJson() {
        String json = serializer.toPrettyJson(activeModel);
        reconstructedModel = serializer.revisionFromJson(json);
    }

    @E("avalio a transação {string} em {string} no modelo reconstruído com os fatos:")
    public void avaliarNoModeloReconstruido(String eventId, String isoTimestamp, DataTable table) {
        EventRecord event = EventRecord.of(
            eventId,
            reconstructedModel.mandatorId(),
            Instant.parse(isoTimestamp),
            parseFactsTable(table)
        );
        lastResult = engine.evaluate(reconstructedModel, event, false);
    }

    @E("o modelo reconstruído deve ser igual ao modelo original")
    public void verificarRoundTripIgual() {
        assertEquals(activeModel, reconstructedModel);
    }

    // -------------------------------------------------------------------------
    // Pesquisa em histórico
    // -------------------------------------------------------------------------

    @Dado("que existem os seguintes eventos gravados no histórico do mandator {string}:")
    public void gravarEventosHistorico(String mandatorId, DataTable table) {
        for (Map<String, String> row : table.asMaps()) {
            eventStore.record(EventRecord.of(
                row.get("eventId"),
                mandatorId,
                Instant.parse(row.get("timestamp")),
                Map.of(
                    "type", row.get("type"),
                    "amount", new BigDecimal(row.get("amount")),
                    "customerId", row.get("customerId")
                )
            ));
        }
    }

    @Quando("pesquiso no mandator {string} compras acima de {int} nos últimos {int} meses a partir de {string} com limite {int}")
    public void pesquisarComprasHistorico(String mandatorId, int minAmount, int months, String refIso, int limit) {
        EventSearchService searchService = new EventSearchService(eventStore, listProvider, engine.operatorRegistry());
        EventQuery query = EventQuery.builder(mandatorId)
            .lastMonths(months, Instant.parse(refIso))
            .filter(ConditionGroup.and(
                ConditionLeaf.of("type", ComparisonOperator.EQUALS, "PURCHASE"),
                ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN, minAmount)
            ))
            .aggregate(
                SearchAggregation.sum("totalAmount", "amount"),
                SearchAggregation.distinctCount("uniqueCustomers", "customerId")
            )
            .facetBy("customerId")
            .sortDirection(SortDirection.DESCENDING)
            .offset(0)
            .limit(limit)
            .build();
        lastSearchPage = searchService.search(query);
    }

    @Então("a pesquisa deve encontrar {long} eventos no total")
    public void verificarTotalPesquisa(long expectedTotal) {
        assertNotNull(lastSearchPage);
        assertEquals(expectedTotal, lastSearchPage.totalMatched());
    }

    @E("a página retornada deve conter {int} eventos começando por {string} e {string}")
    public void verificarItensPagina(int expectedSize, String firstId, String secondId) {
        assertEquals(expectedSize, lastSearchPage.items().size());
        assertEquals(firstId, lastSearchPage.items().get(0).eventId());
        assertEquals(secondId, lastSearchPage.items().get(1).eventId());
    }

    @E("a agregação {string} da pesquisa deve ser {decimal}")
    public void verificarAgregacaoNumerica(String name, double expected) {
        Object actual = lastSearchPage.aggregations().get(name);
        assertNotNull(actual, "Missing search aggregation: " + name);
        assertEquals(expected, ((Number) actual).doubleValue(), 0.0001);
    }

    @E("deve indicar que existem mais páginas")
    public void verificarTemMaisPaginas() {
        assertTrue(lastSearchPage.hasMore());
    }

    // -------------------------------------------------------------------------
    // Concessão de crédito, vigência, agregadores estatísticos e multi-challenger
    // -------------------------------------------------------------------------

    @Dado("que existe um modelo de concessão de crédito para o mandator {string}")
    public void criarModeloCredito(String mandatorId) {
        activeModel = ModelRevision.builder(mandatorId, "credit.underwriting", "Credit Underwriting")
            .status(RevisionStatus.CHAMPION)
            .decisions(List.of(
                new DecisionDefinition("PRE_APPROVED", "Pre-Approved", 10, "#22c55e"),
                new DecisionDefinition("MANUAL_ANALYSIS", "Manual Analysis", 50, "#f59e0b"),
                new DecisionDefinition("REJECTED", "Rejected", 100, "#ef4444")
            ))
            .defaultDecision("MANUAL_ANALYSIS")
            .rules(List.of(
                Rule.builder("income-base", "Good Income Base")
                    .priority(100)
                    .condition(ConditionLeaf.of("monthlyIncome", ComparisonOperator.GREATER_THAN_OR_EQUALS, 5000))
                    .score(50.0, ScoreMode.ADD)
                    .build(),
                Rule.builder("tenure-floor", "Long Employment Score Floor")
                    .priority(90)
                    .condition(ConditionLeaf.of("yearsEmployed", ComparisonOperator.GREATER_THAN_OR_EQUALS, 5))
                    .score(80.0, ScoreMode.MAXIMUM)
                    .build(),
                Rule.builder("default-override", "Hard Default Override")
                    .priority(80)
                    .condition(ConditionLeaf.of("defaulted", ComparisonOperator.EQUALS, true))
                    .score(10.0, ScoreMode.SET)
                    .reasonCodes("ACTIVE_DEFAULT")
                    .build()
            ))
            .finalRules(List.of(
                FinalRule.builder("credit-reject", "Reject Low Score")
                    .priority(100)
                    .condition(ConditionLeaf.of("_score", ComparisonOperator.LESS_THAN, 30))
                    .decision("REJECTED")
                    .output(Map.of("approvedLimit", 0))
                    .build(),
                FinalRule.builder("credit-approve", "Pre-Approve High Score")
                    .priority(90)
                    .condition(ConditionLeaf.of("_score", ComparisonOperator.GREATER_THAN_OR_EQUALS, 75))
                    .decision("PRE_APPROVED")
                    .output(Map.of("approvedLimit", 25000))
                    .build()
            ))
            .build();
        compiledModel = engine.compile(activeModel);
    }

    @Quando("avalio a proposta de crédito {string} em {string} com os fatos:")
    public void avaliarPropostaCredito(String proposalId, String isoTimestamp, DataTable table) {
        EventRecord event = EventRecord.of(proposalId, activeModel.mandatorId(), Instant.parse(isoTimestamp), parseFactsTable(table));
        lastResult = engine.evaluate(compiledModel, event, EvaluationOptions.sandbox());
    }

    @E("a saída final {string} deve ser {int}")
    public void verificarSaidaFinalInt(String key, int expected) {
        Object actual = lastResult.finalOutput().get(key);
        assertNotNull(actual, "Missing finalOutput key: " + key);
        assertEquals(expected, ((Number) actual).intValue());
    }

    @Dado("que existe um modelo promocional com campanha ativa entre {string} e {string}")
    public void criarModeloPromocional(String validFromIso, String validUntilIso) {
        activeModel = ModelRevision.builder("promo-store", "promo.blackfriday", "Black Friday Campaign")
            .status(RevisionStatus.CHAMPION)
            .decisions(List.of(
                new DecisionDefinition("REGULAR", "Regular", 0, "#64748b"),
                new DecisionDefinition("PROMO_APPLIED", "Promo Applied", 50, "#10b981")
            ))
            .defaultDecision("REGULAR")
            .defaultOutput(Map.of("cashbackPercent", 0))
            .rules(List.of(
                Rule.builder("bf-cashback", "Black Friday 15% Cashback")
                    .priority(100)
                    .validFrom(Instant.parse(validFromIso))
                    .validUntil(Instant.parse(validUntilIso))
                    .condition(ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN_OR_EQUALS, 500))
                    .decision("PROMO_APPLIED")
                    .output(Map.of("cashbackPercent", 15))
                    .build()
            ))
            .build();
        compiledModel = engine.compile(activeModel);
    }

    @Quando("avalio a compra promocional {string} em {string} com valor {int}")
    public void avaliarCompraPromocional(String eventId, String isoTimestamp, int amount) {
        EventRecord event = EventRecord.of(eventId, activeModel.mandatorId(), Instant.parse(isoTimestamp), Map.of("amount", amount));
        lastResult = engine.evaluate(compiledModel, event, EvaluationOptions.sandbox());
    }

    @Dado("que existe um modelo estatístico comportamental para o mandator {string}")
    public void criarModeloEstatistico(String mandatorId) {
        activeModel = ModelRevision.builder(mandatorId, "stats.behavior", "Behavioral Statistics")
            .status(RevisionStatus.CHAMPION)
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .counters(List.of(
                CounterDefinition.median("counter.median_amount", "customerId", "amount", 86_400),
                CounterDefinition.standardDeviation("counter.stddev_amount", "customerId", "amount", 86_400),
                CounterDefinition.percentile95("counter.p95_amount", "customerId", "amount", 86_400),
                CounterDefinition.first("counter.first_merchant", "customerId", "merchant", 86_400),
                CounterDefinition.last("counter.last_merchant", "customerId", "merchant", 86_400)
            ))
            .build();
        compiledModel = engine.compile(activeModel);
    }

    @Quando("avalio a sequência de gastos do cliente {string}:")
    public void avaliarSequenciaGastos(String customerId, DataTable table) {
        List<EventRecord> events = new ArrayList<>();
        for (Map<String, String> row : table.asMaps()) {
            events.add(EventRecord.of(
                row.get("eventId"),
                activeModel.mandatorId(),
                Instant.parse(row.get("timestamp")),
                Map.of(
                    "customerId", customerId,
                    "merchant", row.get("merchant"),
                    "amount", new BigDecimal(row.get("amount"))
                )
            ));
        }
        List<EvaluationResult> results = engine.evaluateBatch(compiledModel, events, EvaluationOptions.defaults());
        lastResult = results.get(results.size() - 1);
    }

    @E("o atributo derivado numérico {string} deve ser aproximadamente {decimal}")
    public void verificarAtributoDerivadoAproximado(String name, double expected) {
        Object actual = lastResult.derivedAttributes().get(name);
        assertNotNull(actual, "Missing derived attribute: " + name);
        assertEquals(expected, ((Number) actual).doubleValue(), 0.001);
    }

    @Quando("simulo em paralelo os Challengers com limites de bloqueio {int} e {int} sobre o histórico:")
    public void simularMultiChallengers(int threshold1, int threshold2, DataTable table) {
        ModelRevision ch1 = buildThresholdModel("pix-v2a", championModel.mandatorId(), 2, RevisionStatus.CHALLENGER, threshold1);
        ModelRevision ch2 = buildThresholdModel("pix-v2b", championModel.mandatorId(), 3, RevisionStatus.CHALLENGER, threshold2);

        List<EventRecord> history = new ArrayList<>();
        for (Map<String, String> row : table.asMaps()) {
            history.add(EventRecord.labeled(
                row.get("eventId"),
                championModel.mandatorId(),
                Instant.parse(row.get("timestamp")),
                Map.of("amount", new BigDecimal(row.get("amount"))),
                row.get("label")
            ));
        }

        SimulationEngine simEngine = new SimulationEngine(engine);
        lastMultiReports = simEngine.simulateChallengers(
            championModel,
            List.of(ch1, ch2),
            history,
            SimulationConfig.fraudDefaults(),
            listProvider
        );
    }

    @Então("devo receber {int} relatórios de simulação paralela")
    public void verificarQtdRelatoriosParalelos(int expectedCount) {
        assertNotNull(lastMultiReports);
        assertEquals(expectedCount, lastMultiReports.size());
    }

    @E("o relatório {int} deve registrar {long} decisões alteradas com catch rate de {decimal}")
    public void verificarRelatorioParaleloCatchRate(int oneBasedIndex, long changedCount, double catchRate) {
        SimulationReport report = lastMultiReports.get(oneBasedIndex - 1);
        assertEquals(changedCount, report.changedEventCount());
        assertEquals(catchRate, report.challenger().confusionMetrics().catchRate(), 0.0001);
    }

    @E("o relatório {int} deve registrar {long} decisões alteradas com false positive rate de {decimal}")
    public void verificarRelatorioParaleloFpr(int oneBasedIndex, long changedCount, double fpr) {
        SimulationReport report = lastMultiReports.get(oneBasedIndex - 1);
        assertEquals(changedCount, report.changedEventCount());
        assertEquals(fpr, report.challenger().confusionMetrics().falsePositiveRate(), 0.0001);
    }

    // -------------------------------------------------------------------------
    // Builders & helpers
    // -------------------------------------------------------------------------

    private ModelRevision buildFraudModel(String mandatorId) {
        return ModelRevision.builder(mandatorId, "payments.fraud", "Payments Fraud Champion")
            .id("payments-fraud-v1")
            .version(1)
            .status(RevisionStatus.CHAMPION)
            .executionStrategy(ExecutionStrategy.ALL_MATCHES)
            .attributes(List.of(
                AttributeDefinition.required("card.id", "Card ID", AttributeType.STRING),
                AttributeDefinition.required("card.number", "Card Number", AttributeType.STRING),
                AttributeDefinition.required("merchant.id", "Merchant ID", AttributeType.STRING),
                AttributeDefinition.required("amount", "Amount", AttributeType.NUMBER),
                AttributeDefinition.required("country", "Country", AttributeType.STRING),
                AttributeDefinition.of("ip", "IP Address", AttributeType.IP_ADDRESS),
                AttributeDefinition.of("account.created", "Account Created At", AttributeType.DATE),
                AttributeDefinition.of("location", "Coordinates", AttributeType.GEOLOCATION)
            ))
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .counters(List.of(
                CounterDefinition.count("counter.card_merchant_15m", List.of("card.id", "merchant.id"), 900),
                CounterDefinition.distinctCount("counter.card_distinct_amounts_15m", "card.id", "amount", 900),
                new CounterDefinition("counter.card_avg_amount_1h", null, List.of("card.id"), "amount", CounterAggregation.AVERAGE, 3600, false, null)
            ))
            .precedents(List.of(
                PrecedentDefinition.previousValue("precedent.prev_country", "card.id", "country"),
                PrecedentDefinition.secondsSincePrevious("precedent.secs_since_last", "card.id"),
                PrecedentDefinition.changedFromPrevious("precedent.country_changed", "card.id", "country"),
                PrecedentDefinition.geoSpeedKilometersPerHour("precedent.geo_speed_kmh", "card.id", "location")
            ))
            .rules(List.of(
                Rule.builder("new-account-round-amount", "New Account With Round Amount")
                    .priority(100)
                    .condition(ConditionGroup.and(
                        ConditionLeaf.of("account.created", TemporalOperator.WITHIN_LAST, "7d"),
                        ConditionLeaf.of("amount", ComparisonOperator.IS_MULTIPLE_OF, 500)
                    ))
                    .score(30.0, ScoreMode.ADD)
                    .reasonCodes("NEW_ACCOUNT_ROUND_AMOUNT")
                    .build(),
                Rule.builder("overnight-weekend", "Overnight Weekend Transaction")
                    .priority(95)
                    .condition(ConditionGroup.and(
                        ConditionLeaf.of("_timestamp", TemporalOperator.TIME_OF_DAY_BETWEEN, List.of("22:00", "05:00")),
                        ConditionLeaf.of("_timestamp", TemporalOperator.DAY_OF_WEEK_IN, List.of("SATURDAY", "SUNDAY"))
                    ))
                    .score(25.0, ScoreMode.ADD)
                    .reasonCodes("OVERNIGHT_WEEKEND")
                    .build(),
                Rule.builder("high-risk-bin", "High Risk Card BIN")
                    .priority(90)
                    .condition(ConditionLeaf.prefixInList("card.number", "high_risk_bins"))
                    .score(50.0, ScoreMode.ADD)
                    .reasonCodes("HIGH_RISK_BIN")
                    .build(),
                Rule.builder("datacenter-ip", "VPN or Datacenter IP Range")
                    .priority(85)
                    .condition(ConditionLeaf.of("ip", NetworkGeolocationOperator.IP_IN_CIDR, List.of("10.0.0.0/8", "172.16.0.0/12")))
                    .score(40.0, ScoreMode.ADD)
                    .reasonCodes("DATACENTER_IP")
                    .build(),
                Rule.builder("merchant-velocity-burst", "Same Card & Merchant Burst")
                    .priority(80)
                    .condition(ConditionLeaf.of("counter.card_merchant_15m", ComparisonOperator.GREATER_THAN_OR_EQUALS, 3))
                    .score(45.0, ScoreMode.ADD)
                    .reasonCodes("MERCHANT_VELOCITY_BURST")
                    .build(),
                Rule.builder("impossible-travel", "Impossible Travel Between Countries")
                    .priority(75)
                    .condition(ConditionGroup.and(
                        ConditionLeaf.of("precedent.country_changed", ComparisonOperator.EQUALS, true),
                        ConditionLeaf.of("precedent.secs_since_last", ComparisonOperator.LESS_THAN, 300),
                        ConditionLeaf.comparingField("country", ComparisonOperator.NOT_EQUALS, "precedent.prev_country")
                    ))
                    .score(55.0, ScoreMode.ADD)
                    .reasonCodes("IMPOSSIBLE_TRAVEL")
                    .build(),
                Rule.builder("far-from-home", "Transaction Far From Home Coordinates")
                    .priority(70)
                    .condition(ConditionLeaf.of("location", NetworkGeolocationOperator.GEO_DISTANCE_GREATER_THAN, Map.of(
                        "lat", -23.5505,
                        "lon", -46.6333,
                        "km", 1000
                    )))
                    .score(30.0, ScoreMode.ADD)
                    .reasonCodes("FAR_FROM_HOME")
                    .build(),
                Rule.builder("shadow-gps-speed", "Shadow Impossible Travel Speed")
                    .priority(60)
                    .shadow()
                    .condition(ConditionLeaf.of("precedent.geo_speed_kmh", ComparisonOperator.GREATER_THAN, 900))
                    .score(100.0)
                    .decision("DECLINE")
                    .reasonCodes("SHADOW_GPS_SPEED")
                    .build(),
                Rule.builder("shadow-amount-3x-avg", "Shadow Amount > 3x Prior Average")
                    .priority(55)
                    .shadow()
                    .condition(ConditionLeaf.comparingField("amount", ComparisonOperator.GREATER_THAN, "counter.card_avg_amount_1h", 3.0))
                    .score(50.0)
                    .reasonCodes("SHADOW_AMOUNT_SPIKE")
                    .build()
            ))
            .finalRules(List.of(
                FinalRule.builder("final-decline", "Decline on Score >= 80")
                    .priority(100)
                    .condition(ConditionLeaf.of("_score", ComparisonOperator.GREATER_THAN_OR_EQUALS, 80))
                    .decision("DECLINE")
                    .output(Map.of("blockTransaction", true))
                    .build(),
                FinalRule.builder("final-review", "Review on Score >= 40")
                    .priority(50)
                    .condition(ConditionLeaf.of("_score", ComparisonOperator.GREATER_THAN_OR_EQUALS, 40))
                    .decision("REVIEW")
                    .output(Map.of("createCase", true))
                    .build()
            ))
            .build();
    }

    private ModelRevision buildThresholdModel(String id, String mandatorId, int version, RevisionStatus status, int threshold) {
        return ModelRevision.builder(mandatorId, "pix.rules", "PIX Fraud Rules")
            .id(id)
            .version(version)
            .status(status)
            .decisions(DecisionDefinition.fraudDefaults())
            .defaultDecision("APPROVE")
            .rules(List.of(
                Rule.builder("high-amount", "High Amount")
                    .priority(100)
                    .condition(ConditionLeaf.of("amount", ComparisonOperator.GREATER_THAN_OR_EQUALS, threshold))
                    .score(100.0)
                    .decision("DECLINE")
                    .reasonCodes("HIGH_AMOUNT")
                    .build()
            ))
            .build();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseFactsTable(DataTable table) {
        Map<String, Object> root = new LinkedHashMap<>();
        for (Map<String, String> row : table.asMaps()) {
            String path = row.get("campo");
            String rawVal = row.get("valor");
            Object parsedVal = parseScalar(path, rawVal);

            String[] parts = path.split("\\.");
            Map<String, Object> current = root;
            for (int i = 0; i < parts.length - 1; i++) {
                current = (Map<String, Object>) current.computeIfAbsent(parts[i], k -> new LinkedHashMap<>());
            }
            current.put(parts[parts.length - 1], parsedVal);
        }
        return root;
    }

    private Object parseScalar(String path, String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        // Keep card numbers and document numbers as Strings
        if (path.endsWith("number") || path.endsWith("document") || path.endsWith("id")) {
            return trimmed;
        }
        if ("true".equalsIgnoreCase(trimmed)) {
            return true;
        }
        if ("false".equalsIgnoreCase(trimmed)) {
            return false;
        }
        if (trimmed.matches("^-?\\d+(\\.\\d+)?$")) {
            return trimmed.contains(".") ? new BigDecimal(trimmed) : Long.parseLong(trimmed);
        }
        return trimmed;
    }
}
