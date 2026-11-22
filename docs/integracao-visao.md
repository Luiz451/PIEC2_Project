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
