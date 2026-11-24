# language: pt
Funcionalidade: Prevenção a fraude em pagamentos em tempo real
  Como um motor de decisão estilo IBM Safer Payments
  Quero avaliar transações usando regras declarativas, listas masterdata, counters, precedents e final rules
  Para aprovar, enviar para revisão ou bloquear transações com transparência e baixa latência

  Contexto:
    Dado que o modelo de prevenção a fraude do mandator "payments-br" está carregado e compilado
    E que as listas masterdata padrão de fraude estão configuradas para "payments-br"

  Cenário: Aprovar transação legítima em horário comercial
    Quando avalio a transação "tx-legit-1" em "2026-12-14T14:30:00Z" com os fatos:
      | campo            | valor                |
      | card.id          | CARD-100             |
      | card.number      | 4222220000111111     |
      | merchant.id      | MERCH-SUPERMARKET    |
      | amount           | 142.75               |
      | country          | BR                   |
      | ip               | 187.10.20.30         |
      | account.created  | 2025-01-10T10:00:00Z |
      | location         | -23.5505,-46.6333    |
    Então a decisão deve ser "APPROVE"
    E o score final deve ser 0.0
    E nenhum motivo de risco deve ser registrado

  Cenário: Enviar para revisão por conta nova na madrugada com valor redondo
    Quando avalio a transação "tx-night-1" em "2026-12-13T03:15:00Z" com os fatos:
      | campo            | valor                |
      | card.id          | CARD-200             |
      | card.number      | 4222220000222222     |
      | merchant.id      | MERCH-ELECTRONICS    |
      | amount           | 1500                 |
      | country          | BR                   |
      | ip               | 187.10.20.31         |
      | account.created  | 2026-12-10T12:00:00Z |
      | location         | -23.5505,-46.6333    |
    Então a decisão deve ser "REVIEW"
    E o score final deve ser 55.0
    E os motivos devem conter "NEW_ACCOUNT_ROUND_AMOUNT" e "OVERNIGHT_WEEKEND"
    E a regra final disparada deve ser "final-review"

  Cenário: Bloquear imediatamente por BIN de alto risco e IP de VPN/datacenter
    Quando avalio a transação "tx-bin-vpn" em "2026-12-14T11:00:00Z" com os fatos:
      | campo            | valor                |
      | card.id          | CARD-300             |
      | card.number      | 4111119999888877     |
      | merchant.id      | MERCH-GIFT           |
      | amount           | 300                  |
      | country          | BR                   |
      | ip               | 10.45.12.8           |
      | account.created  | 2024-06-01T10:00:00Z |
      | location         | -23.5505,-46.6333    |
    Então a decisão deve ser "DECLINE"
    E o score final deve ser 90.0
    E os motivos devem conter "HIGH_RISK_BIN" e "DATACENTER_IP"
    E a regra final disparada deve ser "final-decline"

  Cenário: Detectar rajada no mesmo estabelecimento (índice composto) e viagem impossível
    Quando avalio a transação "tx-seq-1" em "2026-12-14T10:00:00Z" com os fatos:
      | campo            | valor                |
      | card.id          | CARD-400             |
      | card.number      | 4222220000444444     |
      | merchant.id      | MERCH-JEWELRY        |
      | amount           | 200                  |
      | country          | BR                   |
      | ip               | 187.10.20.40         |
      | account.created  | 2023-05-01T10:00:00Z |
      | location         | -23.5505,-46.6333    |
    E avalio a transação "tx-seq-2" em "2026-12-14T10:02:00Z" com os fatos:
      | campo            | valor                |
      | card.id          | CARD-400             |
      | card.number      | 4222220000444444     |
      | merchant.id      | MERCH-JEWELRY        |
      | amount           | 200.00               |
      | country          | BR                   |
      | ip               | 187.10.20.40         |
      | account.created  | 2023-05-01T10:00:00Z |
      | location         | -23.5505,-46.6333    |
    E avalio a transação "tx-seq-3" em "2026-12-14T10:04:00Z" com os fatos:
      | campo            | valor                |
      | card.id          | CARD-400             |
      | card.number      | 4222220000444444     |
      | merchant.id      | MERCH-JEWELRY        |
      | amount           | 200                  |
      | country          | JP                   |
      | ip               | 187.10.20.40         |
      | account.created  | 2023-05-01T10:00:00Z |
      | location         | 35.6762,139.6503     |
    Então a decisão deve ser "DECLINE"
    E o score final deve ser 130.0
    E os motivos devem conter "MERCHANT_VELOCITY_BURST" e "IMPOSSIBLE_TRAVEL"
    E o atributo derivado "counter.card_merchant_15m" deve ser 3
    E o atributo derivado "counter.card_distinct_amounts_15m" deve ser 1
    E o atributo derivado "precedent.prev_country" deve ser "BR"
    E o atributo derivado "precedent.secs_since_last" deve ser 120

  Cenário: Observar regra em modo SHADOW e calcular velocidade de viagem GPS por Precedent
    Quando avalio a transação "tx-gps-1" em "2026-12-14T10:00:00Z" com os fatos:
      | campo            | valor                |
      | card.id          | CARD-600             |
      | card.number      | 4222220000666666     |
      | merchant.id      | MERCH-SP             |
      | amount           | 100                  |
      | country          | BR                   |
      | ip               | 187.10.20.60         |
      | account.created  | 2023-01-01T10:00:00Z |
      | location         | -23.5505,-46.6333    |
    E avalio a transação "tx-gps-2" em "2026-12-14T10:10:00Z" com os fatos:
      | campo            | valor                |
      | card.id          | CARD-600             |
      | card.number      | 4222220000666666     |
      | merchant.id      | MERCH-RJ             |
      | amount           | 400                  |
      | country          | BR                   |
      | ip               | 187.10.20.61         |
      | account.created  | 2023-01-01T10:00:00Z |
      | location         | -22.9068,-43.1729    |
    Então a decisão deve ser "APPROVE"
    E o score final deve ser 0.0
    E a regra em modo shadow "shadow-gps-speed" deve ter disparado
    E a regra em modo shadow "shadow-amount-3x-avg" deve ter disparado

  Cenário: Controlar nível de trace entre FULL, MATCHED_ONLY e NONE mantendo mesma decisão
    Quando avalio a transação "tx-trace-1" em "2026-12-14T11:00:00Z" com nível de trace "NONE" e fatos:
      | campo            | valor                |
      | card.id          | CARD-500             |
      | card.number      | 4111119999888877     |
      | merchant.id      | MERCH-A              |
      | amount           | 300                  |
      | country          | BR                   |
      | ip               | 10.45.12.8           |
      | account.created  | 2024-06-01T10:00:00Z |
      | location         | -23.5505,-46.6333    |
    Então a decisão deve ser "DECLINE"
    E o score final deve ser 90.0
    E a quantidade de traces de regras deve ser 0
    Quando avalio a transação "tx-trace-2" em "2026-12-14T11:01:00Z" com nível de trace "MATCHED_ONLY" e fatos:
      | campo            | valor                |
      | card.id          | CARD-501             |
      | card.number      | 4111119999888877     |
      | merchant.id      | MERCH-A              |
      | amount           | 300                  |
      | country          | BR                   |
      | ip               | 10.45.12.8           |
      | account.created  | 2024-06-01T10:00:00Z |
      | location         | -23.5505,-46.6333    |
    Então a decisão deve ser "DECLINE"
    E a quantidade de traces de regras deve ser 2
