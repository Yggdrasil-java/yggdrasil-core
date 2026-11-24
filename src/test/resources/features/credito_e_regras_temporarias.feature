# language: pt
Funcionalidade: Concessão de crédito, vigência de campanhas, agregadores estatísticos e multi-challenger
  Como usuário de um motor de decisão genérico
  Quero configurar decisões próprias de negócio, janelas de vigência, estatísticas comportamentais e comparar vários Challengers em paralelo
  Para suportar crédito, campanhas promocionais e análise de anomalias além de fraude

  Cenário: Avaliar concessão de crédito com decisões customizadas e ScoreMode MAXIMUM e SET
    Dado que existe um modelo de concessão de crédito para o mandator "credit-bank"
    Quando avalio a proposta de crédito "prop-1" em "2026-12-14T10:00:00Z" com os fatos:
      | campo          | valor |
      | monthlyIncome  | 8500  |
      | yearsEmployed  | 6     |
      | defaulted      | false |
    Então a decisão deve ser "PRE_APPROVED"
    E o score final deve ser 80.0
    E a saída final "approvedLimit" deve ser 25000
    Quando avalio a proposta de crédito "prop-2" em "2026-12-14T10:05:00Z" com os fatos:
      | campo          | valor |
      | monthlyIncome  | 8500  |
      | yearsEmployed  | 6     |
      | defaulted      | true  |
    Então a decisão deve ser "REJECTED"
    E o score final deve ser 10.0

  Cenário: Aplicar regra promocional apenas dentro da janela de vigência validFrom e validUntil
    Dado que existe um modelo promocional com campanha ativa entre "2026-11-20T00:00:00Z" e "2026-11-30T23:59:59Z"
    Quando avalio a compra promocional "bf-1" em "2026-11-25T15:00:00Z" com valor 600
    Então a decisão deve ser "PROMO_APPLIED"
    E a saída final "cashbackPercent" deve ser 15
    Quando avalio a compra promocional "bf-2" em "2026-12-05T15:00:00Z" com valor 600
    Então a decisão deve ser "REGULAR"
    E a saída final "cashbackPercent" deve ser 0

  Cenário: Calcular mediana, desvio padrão, percentil 95, primeiro e último valor no histórico do cliente
    Dado que existe um modelo estatístico comportamental para o mandator "analytics"
    Quando avalio a sequência de gastos do cliente "CLI-99":
      | eventId | timestamp            | merchant | amount |
      | g-1     | 2026-12-13T10:00:00Z | PADARIA  | 10     |
      | g-2     | 2026-12-13T10:01:00Z | MERCADO  | 20     |
      | g-3     | 2026-12-13T10:02:00Z | FARMACIA | 30     |
      | g-4     | 2026-12-13T10:03:00Z | POSTO    | 40     |
      | g-5     | 2026-12-13T10:04:00Z | JOALHERIA| 100    |
    Então o atributo derivado "counter.median_amount" deve ser 30
    E o atributo derivado "counter.p95_amount" deve ser 100
    E o atributo derivado "counter.first_merchant" deve ser "PADARIA"
    E o atributo derivado "counter.last_merchant" deve ser "JOALHERIA"
    E o atributo derivado numérico "counter.stddev_amount" deve ser aproximadamente 31.6228

  Cenário: Comparar múltiplos Challengers em paralelo contra o mesmo Champion via Virtual Threads
    Dado que existe um modelo Champion "pix-v1" versão 1 para o mandator "pix" bloqueando valores a partir de 1000
    Quando simulo em paralelo os Challengers com limites de bloqueio 700 e 400 sobre o histórico:
      | eventId | timestamp            | amount | label |
      | m-1     | 2026-12-13T10:00:00Z | 1200   | FRAUD |
      | m-2     | 2026-12-13T10:01:00Z | 800    | FRAUD |
      | m-3     | 2026-12-13T10:02:00Z | 500    | LEGIT |
      | m-4     | 2026-12-13T10:03:00Z | 100    | LEGIT |
    Então devo receber 2 relatórios de simulação paralela
    E o relatório 1 deve registrar 1 decisões alteradas com catch rate de 1.0
    E o relatório 2 deve registrar 2 decisões alteradas com false positive rate de 0.5
