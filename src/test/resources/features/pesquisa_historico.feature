# language: pt
Funcionalidade: Pesquisa declarativa no histórico de transações
  Como analista de risco ou aplicação integrada
  Quero pesquisar eventos históricos por período e filtros declarativos (ex: compras nos últimos 3 meses acima de 3000)
  Para investigar padrões, auditar decisões e selecionar massas para simulação

  Cenário: Pesquisar compras nos últimos 3 meses com valor acima de 3000 com paginação
    Dado que existem os seguintes eventos gravados no histórico do mandator "retail":
      | eventId    | timestamp            | type     | amount | customerId |
      | tx-antiga  | 2026-08-01T10:00:00Z | PURCHASE | 5000   | C1         |
      | tx-baixa   | 2026-10-15T10:00:00Z | PURCHASE | 2500   | C1         |
      | tx-estorno | 2026-10-20T10:00:00Z | REFUND   | 4500   | C1         |
      | tx-1       | 2026-10-01T12:00:00Z | PURCHASE | 3200   | C1         |
      | tx-2       | 2026-11-10T15:00:00Z | PURCHASE | 4800   | C2         |
      | tx-3       | 2026-12-10T09:00:00Z | PURCHASE | 9100   | C1         |
    Quando pesquiso no mandator "retail" compras acima de 3000 nos últimos 3 meses a partir de "2026-12-13T18:00:00Z" com limite 2
    Então a pesquisa deve encontrar 3 eventos no total
    E a página retornada deve conter 2 eventos começando por "tx-3" e "tx-2"
    E a agregação "totalAmount" da pesquisa deve ser 17100.0
    E a agregação "uniqueCustomers" da pesquisa deve ser 2
    E deve indicar que existem mais páginas
