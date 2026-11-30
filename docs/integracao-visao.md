# Recepção de eventos da visão computacional

O ERP recebe eventos do contrato v2 em `POST /api/v1/cv/events`. A versão do corpo segue o contrato da visão. A versão no caminho segue a API do ERP. O publicador usa `CV_WEBHOOK_URL` com a URL da rota e `CV_WEBHOOK_TOKEN` com o mesmo valor configurado no ERP. Injete o token pelo ambiente de cada processo.

| Resposta | Significado |
|---|---|
| 201 | O evento foi gravado pela primeira vez. |
| 200 | O mesmo ID e corpo já estavam gravados. |
| 409 | O mesmo ID já está associado a outro corpo. |
| 400 | O contrato ou a chave de idempotência é inválido. |
| 401 | Falta autenticação válida. |
| 503 | O receptor está sem token configurado. |

O header `Idempotency-Key` precisa ser igual ao `event_id` do JSON. A chave primária em `cv_events` garante unicidade no banco. A gravação preserva o envelope, a sessão, a origem e a hora da recepção. Em replay, use `video_offset_ms` para localizar o quadro no vídeo. Os eventos ficam disponíveis para a integração. A apresentação no painel e a vinculação a fazendas e acessos dependem do consumidor de negócio que usar esses registros.

A suíte `CvEventHttpTest` abre o servidor em loopback, envia o contrato por HTTP e confere reenvio, conflito, autenticação, validação da versão e linhas gravadas.

```bash
cd backend-java
bash mvnw -Dspring.profiles.active=test -Dspring.datasource.driver-class-name=org.h2.Driver test
```

## Vínculo de câmera e consulta

Cadastre o `source_id` emitido pelo publicador em `cv_camera` com o UUID de uma fazenda existente. O cadastro é feito no banco do ERP por um operador autorizado. Use identificadores distintos para câmeras de outras fazendas. O vínculo vale para o histórico daquela fonte, inclusive para eventos recebidos antes do cadastro. Se uma câmera mudar de fazenda, configure outro identificador no publicador para preservar a atribuição histórica.

```sql
INSERT INTO cv_camera (source_id, fazenda_id)
VALUES ('camera-curral-1', '<UUID-da-fazenda>');
```

O endpoint `GET /api/v1/cv/fazendas/{fazendaId}/resumo` usa `Authorization: Bearer` com o valor de `CV_REPORT_TOKEN`. Essa credencial é interna ao ERP e dá acesso à consulta das fazendas. Mantenha-a no servidor. O painel para operadores precisa do controle de acesso por fazenda na sua própria sessão.

- Sem parâmetros, a consulta usa eventos ao vivo registrados para aquela fazenda.
- Para consultar uma gravação, use `?timeBasis=replay&sessionId=<sessao>`. A seleção explícita impede somar vídeo gravado com eventos ao vivo ou combinar replays diferentes.
- `passages` agrupa entradas e saídas por `accessId` no escopo selecionado. Configure uma única fonte de contagem para cada acesso físico.
- `occupancy` retorna a última estimativa de cada região por câmera, com hora, sessão e posição no vídeo quando aplicável. A ordem de um replay usa o tempo do vídeo. A hora de recepção desempata leituras com a mesma referência temporal.
- `alerts` retorna os eventos mais recentes. `alertLimit` aceita 1 a 200, com padrão 50.
- Eventos de câmeras sem vínculo continuam na tabela de ingestão e entram nas consultas depois do cadastro. A migração V5 prepara os eventos gravados anteriormente pela V4.

A consulta fornece os dados do painel. As contagens e os alertas refletem a saída do detector e estão sujeitos aos critérios de validação de cada câmera.
