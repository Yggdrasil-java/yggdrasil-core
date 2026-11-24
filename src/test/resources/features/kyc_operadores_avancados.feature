# language: pt
Funcionalidade: Triagem KYC, operadores avançados e serialização JSON
  Como integrador do motor Yggdrasil
  Quero utilizar operadores de similaridade, conjuntos, texto e serialização JSON completa
  Para atender casos de KYC/compliance e persistência fiel no backend

  Cenário: Sinalizar cadastro por similaridade de nome em sanções e tags de risco
    Dado que existe um modelo de KYC para o mandator "onboarding"
    Quando avalio o cadastro "kyc-1" com os fatos:
      | campo      | valor                  |
      | fullName   | Jonh Doe               |
      | email      | alerta@empresa.com     |
      | document   | 12345678901            |
      | tags       | VIP,CRYPTO,PEP         |
      | notes      |                        |
    Então a decisão deve ser "REVIEW"
    E os motivos devem conter "SANCTIONS_FUZZY_HIT" e "HIGH_RISK_TAG"

  Cenário: Preservar comportamento idêntico após serializar e desserializar modelo em JSON
    Dado que o modelo de prevenção a fraude do mandator "payments-br" está carregado e compilado
    E que as listas masterdata padrão de fraude estão configuradas para "payments-br"
    Quando serializo o modelo para JSON e o reconstruo a partir do JSON
    E avalio a transação "tx-json-1" em "2026-12-14T11:00:00Z" no modelo reconstruído com os fatos:
      | campo            | valor                |
      | card.id          | CARD-900             |
      | card.number      | 4111119999888877     |
      | merchant.id      | MERCH-GIFT           |
      | amount           | 300                  |
      | country          | BR                   |
      | ip               | 10.45.12.8           |
      | account.created  | 2024-06-01T10:00:00Z |
      | location         | -23.5505,-46.6333    |
    Então a decisão deve ser "DECLINE"
    E o score final deve ser 90.0
    E o modelo reconstruído deve ser igual ao modelo original
