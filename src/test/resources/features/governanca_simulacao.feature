# language: pt
Funcionalidade: Governança Champion/Challenger e Simulação (Backtesting)
  Como um analista de risco
  Quero clonar o modelo Champion para um Challenger editável, simular o impacto sobre transações históricas e promover com segurança
  Para melhorar a captura de fraude sem degradar a produção

  Cenário: Impedir edição direta do Champion, clonar para Challenger e promover após validação
    Dado que existe um modelo Champion "pix-v1" versão 1 para o mandator "pix" bloqueando valores a partir de 1000
    Então tentar editar diretamente o Champion deve ser recusado por governança
    Quando clono o Champion para um Challenger "pix-v2" versão 2 ajustando o limite de bloqueio para 500
    E promovo o Challenger "pix-v2" substituindo o Champion atual
    Então o novo Champion deve ser "pix-v2" com status "CHAMPION"
    E o modelo anterior "pix-v1" deve ficar com status "ARCHIVED"

  Cenário: Simular Champion vs Challenger sobre histórico rotulado sem poluir produção
    Dado que existe um modelo Champion "pix-v1" versão 1 para o mandator "pix" bloqueando valores a partir de 1000
    E existe um Challenger "pix-v2" versão 2 bloqueando valores a partir de 500
    Quando executo a simulação de fraude sobre as transações históricas:
      | eventId | timestamp            | amount | label |
      | h-1     | 2026-12-13T10:00:00Z | 1200   | FRAUD |
      | h-2     | 2026-12-13T10:01:00Z | 750    | FRAUD |
      | h-3     | 2026-12-13T10:02:00Z | 600    | LEGIT |
      | h-4     | 2026-12-13T10:03:00Z | 150    | LEGIT |
    Então a simulação deve processar 4 eventos com 2 decisões alteradas
    E a transição de decisão de "APPROVE" para "DECLINE" deve ocorrer 2 vezes
    E o Champion deve ter catch rate de 0.5 e false positive rate de 0.0
    E o Challenger deve ter catch rate de 1.0 e false positive rate de 0.5
    E o EventStore de produção do mandator "pix" deve permanecer com 0 eventos
