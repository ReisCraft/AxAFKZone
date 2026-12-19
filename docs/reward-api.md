# API de integração de recompensas

A API abaixo é o contrato do ReisAxAFKZone para consumidores externos. Não
renomeia o plugin Bukkit (`AxAFKZone`) nem exige a presença de um add-on.

## Identidade e configuração

Cada sorteio recebe um `operationId` (UUID) independente, mesmo que o mesmo
prêmio seja sorteado duas vezes. A dupla `zone + rewardId` identifica a
recompensa configurada. Uma chamada direta a `Reward.run(player)` não
possui zona; não confundi-la com uma zona chamada "null".

Recomenda-se adicionar um identificador explícito, único por zona, a cada
recompensa:

```yaml
rewards:
  - id: diamond
    chance: 25.0
    display: "Diamante"
    items:
      - amount: 1
        material: diamond
```

O ID aceita letras ASCII, dígitos, ponto, underscore e hífen (1–128 caracteres,
começando por letra ou dígito). Não utilizar o prefixo reservado `legacy-`.
IDs explícitos duplicados na mesma zona são rejeitados. Não é obrigatório
editar arquivos legados: sem ID explícito, o plugin deriva um SHA-256 do
payload configurado (itens e comandos), independentemente da ordem de
chaves YAML, chance e nome de exibição. Alterar o payload altera a identidade
legada. Entradas legadas com payload idêntico compartilham a identidade
lógica, mas não o identificador de operação; configure IDs explícitos para
distingui-las. Não use Material ou display como identidade.

## Dependência

O consumidor depende de `com.artillexstudios:AxAFKZone` compilado a partir
da revisão compatível, com escopo Maven `provided` ou Gradle `compileOnly`.
O plugin produtor deve estar instalado no servidor:

```yaml
depend: [AxAFKZone]
```

Não sombreamos a API no add-on: ambas as partes devem compartilhar as classes
do produtor. A versão pública de distribuição ainda precisa ser definida;
até lá, utilize o artefato da revisão de desenvolvimento fixada ou instale-o
no repositório Maven local com `mvn install`. Não publique esta versão como
uma atualização oficial do upstream.

## Fluxo e contratos

1. O produtor sorteia a recompensa e cria um `RewardGrant` com UUID de operação,
   jogador, origem, instante, ID, display, itens e comandos. Os itens são
   clonados na construção e na leitura; comandos e lista de itens não podem
   ser modificados na estrutura original.
2. `PlayerPreRewardEvent` ocorre no scheduler do jogador antes de qualquer
   comando ou item. É cancelável; cancelar suprime a entrega inteira, não grava
   uma recompensa em nenhum banco. Para armazenamento durável use o serviço.
3. O produtor consulta `RewardInterceptor` no Bukkit ServicesManager. Só
   utiliza o provider selecionado pelo ServicesManager. Ausência de provider
   mantém a entrega padrão.
4. O provider retorna um `CompletionStage<RewardDecision>`:
   - `PASS`: nenhuma ação externa ocorreu, autorização para entrega padrão;
   - `STORED`: responsabilidade transferida e confirmada de forma durável;
   - `DISCARDED`: descarte intencional registrado de forma durável;
   - `REJECTED`: recusa conhecida antes de qualquer armazenamento/entrega (ex.: limite atingido); não autoriza fallback, não gera retry nem representa descarte durável.
5. O produtor aguarda a resposta sem bloquear a thread do jogador, com limite
   de 30 segundos. A exceção, resposta nula ou timeout gera `UNCERTAIN`, sem
   fallback ou retry automático. Uma confirmação tardia deve ser reconciliada
   pelo provider usando o mesmo ID de operação.
6. A entrega padrão despacha comandos no scheduler global e adiciona itens
   no scheduler do jogador, soltando excedentes conforme o comportamento
   original. Um comando que falha pode ter efeitos parciais: nunca repetir
   automaticamente.
7. `PlayerRewardEvent` notifica o resultado terminal quando há uma sessão do
   jogador disponível. Não é cancelável. O resultado também está disponível
   pela futura retornada de `Reward.deliver(player, zone)`.

A API de eventos encontra-se em `com.artillexstudios.axafkzone.api.events`;
os tipos públicos de recompensa, em `com.artillexstudios.axafkzone.api.rewards`.

### Registro do add-on

Registre uma implementação de `RewardInterceptor` com
`Bukkit.getServicesManager().register(RewardInterceptor.class, provider, plugin,
ServicePriority.Normal)` e remova-a no disable. O provider deve:

- retornar rapidamente um stage, fazendo I/O fora das threads Paper/Folia;
- persistir o grant por UUID de operação antes de retornar STORED/DISCARDED;
- nunca usar Bukkit/inventários diretamente numa thread de banco;
- não executar comandos do payload antes de confirmar a política;
- emitir PASS somente se puder comprovar que não produziu efeitos;
- identificar operações pendentes ou incertas para reconciliação.

Não implemente um listener que armazena recompensas depois de entregues e
remove itens do inventário do jogador: isso pode destruir itens preexistentes.

## Resultados e limites

| Resultado | Significado |
|---|---|
| DELIVERED | Itens foram entregues/soltos e, se presentes, comandos despachados com retorno positivo. Não atesta sucesso de outro plugin. |
| STORED | Provider confirmou armazenamento; não houve entrega padrão. |
| DISCARDED | Provider confirmou descarte; não houve entrega padrão. |
| CANCELLED | Evento pré-entrega cancelado; não houve entrega padrão. |
| NOT_DELIVERED | Sessão indisponível antes de entrega conhecida. |
| REJECTED | Consumidor recusou a admissão antes de produzir efeitos; nenhuma entrega padrão. |
| UNCERTAIN | Falha ou efeito potencialmente parcial; requer reconciliação. |

A API não implementa uma caixa persistente nem uma outbox durável no produtor.
Uma interrupção antes do primeiro registro durável pelo consumidor pode perder
um sorteio; logs de falha são diagnóstico, não uma garantia transacional.
Se o jogador ficar indisponível antes da notificação, o resultado é concluído
e situações incertas são registradas em log, mas o evento de jogador pode não
ser emitido. Em caso de desligamento abrupto, a entrega em memória pode ficar
inacabada. Não declarar exatamente uma entrega entre plugins sem idempotência
e reconciliação específicas de cada destino.

## Validação

`mvn verify` compila e executa os testes antes de produzir o JAR. O core mantém o alvo Java 21 (`--release 21`); Mockito 5.20.0 usa Byte Buddy 1.17.7 para permitir executar a suíte também no JDK 25, sem desativar os testes.
Antes de publicar uma API estável, homologar em Paper real com e sem add-on,
validar Folia, desconexões/reload e a recuperação com persistência real.
Os testes unitários com schedulers simulados não substituem essa homologação.

## Contrato de sessão e ciclos (ReisCraft #3)

Carregue `com.artillexstudios.axafkzone.api.sessions.AfkSessionService` pelo Bukkit
ServicesManager. O serviço publica snapshots imutáveis das sessões ativas e
permite inscrição via `subscribe(Listener)`; feche a inscrição ao desligar o
consumidor. Inscreva-se antes de consultar `activeSessions()` e reconcilie os
snapshots pelo UUID estável da sessão. Os callbacks são dados puros, executados
nas threads produtoras (tick/saída e conclusão da entrega), não eventos de
entidade Bukkit: não bloqueie, não faça I/O síncrono nem altere jogador dentro
do callback. Agende toda interação Bukkit no scheduler apropriado. Um
consumidor não deve depender da ordem entre a conclusão de ciclos distintos.

Uma sessão começa quando a primeira zona realmente aceita o jogador (após
permissão/região/limite IP), termina ao deixar a última zona, desconectar,
remover zona ou desligar. Zonas sobrepostas são representadas pela associação
de zonas ao mesmo UUID de sessão; o tempo não é somado duas vezes. O relógio
é o tick produtor existente, em passos de 50 ms concluídos com elegibilidade
observada; não é um segundo cronômetro do addon nem extrapolação de tempo
offline. O primeiro tick começa em zero e não se atribui tempo a intervalos
não observados. O tempo até a próxima recompensa vem do contador existente
por zona e o menor prazo é oferecido por `nextRewardMillis()`. Reload da
configuração da mesma zona preserva a sessão e atualiza o prazo; exclusão ou
desconexão encerra a sessão. O produtor não persiste sessões entre reinícios:
consumidores devem fazer checkpoint dos valores autoritativos, sem reconstruir
o intervalo não observado após um crash.

`AfkSessionEvent` distingue entrada/saída agregada e mudanças de zona durante
sobreposição, preservando motivo, UUID e duração final. `AfkCycleResult`
informa o UUID do ciclo real, sessão, jogador, zona, tempo observado desde
entrada/último ciclo da zona e os resultados finais por UUID de operação,
inclusive ciclos vazios. Os grants temporizados trazem `sessionId` e
`cycleId` adicionais; construtor legado, entrega direta e identificadores de
operação continuam válidos. O resultado terminal do interceptor significa
responsabilidade transferida ou descarte durável, não confirmação de uma
entrega externa posterior.

Artefato: compilar o produtor desta revisão e instalar via Maven local antes
de compilar o addon. A versão upstream permanece inalterada; a revisão
compatível deve ser fixada na documentação do consumidor. Não há alteração de
sorteio, política de recompensa nem configuração nativa de mensagens neste
contrato. Testes e homologação real pendentes.

A saída também enfileira a remoção da chave `Player` no worker do produtor antes
da próxima inspeção da região. Isso evita reaproveitar o contador da conexão
anterior mesmo quando o jogador reconecta entre duas inspeções. Alterações no
mundo observado são publicadas em campo volátil; invalidar o mundo não mantém
uma sessão elegível indevidamente.

