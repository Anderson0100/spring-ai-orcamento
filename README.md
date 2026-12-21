# API de orçamento com Spring Boot e Spring AI

Projeto do desafio da DIO: receber comandos de voz, interpretar a intenção com IA e criar ou consultar transações financeiras por meio de funções Java reais.

Esta versão parte do módulo [05-spring-ai da trilha oficial](https://github.com/digitalinnovationone/dio-spring-boot-learning-track/tree/main/05-spring-ai), de Thiago Poiani/DIO. A base foi importada do commit `9add4345f9f0f75e1a02dcd557c627fdf6187ff7`. O primeiro commit deste repositório preserva essa base; os seguintes mostram a evolução.

**Melhoria principal: validar os dados antes de persistir uma transação, tanto pela API REST quanto pelo Tool Calling.** A entrega inclui testes locais e instruções detalhadas para estudar o fluxo.

## Segurança e escopo

Laboratório de **um usuário**, com dados exclusivamente fictícios. O servidor escuta em
`127.0.0.1`. Configure um segredo aleatório de pelo menos 32 caracteres na variável
`BUDGETING_API_TOKEN`; cada requisição deve enviá-lo no cabeçalho `X-API-Token`.
Sem configuração, a API permanece fechada (503); credencial inválida resulta em 401.
A configuração não substitui autenticação individual, autorização por recurso, isolamento
de dados, TLS ou limites de consumo necessários em produção.

A integração de voz/IA fica desativada por padrão e precisa de opt-in explícito
(`BUDGETING_AI_ENABLED=true`) além da chave OpenAI válida. O teste padrão usa apenas
H2 e um provedor HTTP simulado. A validação de tipo de conteúdo do áudio é uma
barreira preliminar; não verifica o conteúdo binário nem seu formato real.
O Compose exige senhas novas no ambiente e publica o banco apenas no loopback.
Se segredos de desenvolvimento antigos foram reutilizados, rotacione-os.

[Executar verificações no CI](https://github.com/Anderson0100/spring-ai-orcamento/actions).

## 1. O que a aplicação faz

| Método e endereço | Entrada | Resultado |
| --- | --- | --- |
| `POST /transactions` | JSON com descrição, categoria e valor | Cria uma transação, respondendo com HTTP 201. |
| `GET /transactions/{category}` | Categoria no endereço | Lista as transações da categoria, com HTTP 200. |
| `POST /transactions/ai` | Arquivo de áudio no campo `file` | Transcreve, interpreta, executa uma ferramenta e devolve áudio MP3, com HTTP 200. |

A API registra gastos nas categorias `GROCERIES` (mercado/alimentos), `PHARMA` (farmácia) e `AUTO` (automóvel). O escopo mantém as operações do laboratório.

## 2. Como o fluxo de IA funciona

Exemplo de comando: **“Gastei 49 reais e 90 centavos no mercado.”**

```mermaid
flowchart TD
    A[Cliente envia áudio] --> B[TranscriptionModel transforma áudio em texto]
    B --> C[ChatClient envia texto e ferramentas ao modelo]
    C --> D[Modelo solicita uma ferramenta com argumentos]
    D --> E[Spring AI executa o caso de uso Java]
    E --> F[Domínio valida os dados]
    F --> G[Repositório salva ou consulta o banco]
    G --> H[Resultado da ferramenta volta ao modelo]
    H --> I[Modelo produz a resposta final em texto]
    I --> J[TextToSpeechModel gera a voz]
    J --> K[API devolve o MP3]
```

Para criar o gasto, o modelo pode solicitar `persist-transaction` com descrição `Mercado`, valor `4990` e categoria `GROCERIES`. A aplicação constrói uma `Transaction`, aplica as regras e só então chama o repositório.

Na consulta, `list-transactions-by-category` recebe uma categoria e lê o banco. O resultado é fornecido ao modelo para que ele formule a resposta.

**A decisão de solicitar a ferramenta vem do modelo; a execução e as regras pertencem à aplicação.** O modelo recebe descrições das funções e dos parâmetros. Spring AI transforma a solicitação em uma chamada Java. Esse mecanismo é o Tool Calling.

## 3. Melhoria implementada

Na base, o construtor de `Transaction` atribuía diretamente os valores recebidos. Nesta versão, ele verifica:

| Campo | Regra |
| --- | --- |
| `description` | Obrigatória, com até 255 caracteres após remover espaços nas extremidades; não pode conter apenas espaços. |
| `amount` | Inteiro positivo, representando centavos. |
| `category` | Obrigatória e limitada aos valores do enum `Category`. |

As regras ficam no **domínio**, em `Transaction`. Essa posição protege todos os caminhos de criação. Uma validação somente no controller não protegeria necessariamente a chamada direta de uma ferramenta da IA.

```text
POST com JSON ────────────────┐
                             ├─> PersistTransactionUseCase ─> Transaction ─> Repository
Tool Calling da IA ───────────┘                              valida aqui
```

Se os dados forem inválidos, `InvalidTransactionException` interrompe a operação antes de chamar o banco. Na API REST, o tratamento de erros devolve HTTP 400 com uma mensagem JSON. A transação não é salva.

No fluxo de áudio, o Spring AI encaminha o erro da ferramenta ao modelo, permitindo que ele peça a correção em voz. Nesse caso, HTTP 200 significa que a resposta de áudio foi produzida; não significa necessariamente que uma transação foi criada. O teste de ferramenta inválida verifica que o banco permanece vazio e que a mensagem de erro retorna ao modelo.

Exemplo para valor zero:

```json
{"message":"O valor deve ser maior que zero, em centavos."}
```

Como apoio à melhoria:

- A entrada HTTP rejeita valores decimais em vez de truncá-los para um inteiro.
- Entrada, banco e saída mantêm centavos em `long`, removendo a conversão desnecessária para `double` da base.
- A descrição é normalizada com `strip()` e as colunas obrigatórias são não nulas.
- O prompt explica as unidades monetárias e orienta a pedir esclarecimento quando faltam informações.
- Áudios ausentes ou vazios são rejeitados antes de chamar o provedor.

O perfil H2 e os ajustes do script Windows facilitam a execução e a verificação do projeto.

## 4. Tecnologias

| Tecnologia | Uso |
| --- | --- |
| Java 25 | Linguagem e versão exigida pela base. |
| Spring Boot 4.0.5 | Inicialização, configuração e injeção de dependências. |
| Spring Web | Endpoints REST e recebimento de arquivos. |
| Spring AI 2.0.0-M4 | ChatClient, ferramentas, transcrição e geração de voz. |
| Spring Data JPA / Hibernate | Persistência das transações. |
| H2 | Banco em arquivo no perfil local e em memória nos testes. |
| MySQL / Docker Compose | Alternativa de banco mantida do laboratório. |
| Gradle Wrapper 9.4.1 | Compilação, testes, execução e geração do JAR. |
| Lombok | Métodos auxiliares, como getters. |
| JUnit / AssertJ / Mockito / Spring Test | Testes de domínio, HTTP, ferramentas e persistência. |

Foram mantidas as versões de Spring e Gradle da base. `2.0.0-M4` é uma versão milestone do Spring AI; esta entrega não realiza uma migração de versões.

Os modelos configurados são `gpt-4o-mini` para chat, `whisper-1` para transcrição e `gpt-4o-mini-tts` para voz, conforme o laboratório.

## 5. Executar os testes locais

É necessário ter **JDK 25** e acesso à internet na primeira execução para baixar Gradle e dependências. O Wrapper já está incluído; não é necessário instalar Gradle separadamente.

Na raiz do projeto, no PowerShell:

```powershell
java -version
.\gradlew.bat test
```

Em Linux/macOS:

```bash
./gradlew test
```

Os testes padrão usam o perfil `test`, H2 em memória e um servidor HTTP local que simula o provedor. **Não precisam de chave de API, não chamam a OpenAI e não exigem Docker.** O download das dependências ainda usa a internet.

O relatório HTML fica em `build/reports/tests/test/index.html`.

### Selecionar o JDK no PowerShell

Se o Java padrão da máquina for outra versão, configure o JDK 25 no terminal:

```powershell
$env:JAVA_HOME = "C:\caminho\para\seu\jdk-25"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\gradlew.bat --version
```

Substitua o caminho pelo diretório que contém a pasta `bin` do JDK 25. A mudança vale apenas para o processo atual e os programas iniciados por ele.

### Conexão local do Java no Windows

Se aparecer `Unable to establish loopback connection` acompanhado de `UnixDomainSockets`, configure um diretório curto para os sockets temporários:

```powershell
$javaSocketDir = Join-Path $env:USERPROFILE '.java-sockets'
New-Item -ItemType Directory -Path $javaSocketDir -Force | Out-Null
$env:JAVA_TOOL_OPTIONS = '-Djdk.net.unixdomain.tmpdir="' + $javaSocketDir + '"'
.\gradlew.bat test
```

Esse ajuste foi necessário no ambiente Windows usado nesta entrega. A propriedade está nas [orientações de rede do Java](https://docs.oracle.com/en/java/javase/24/core/java-networking.html). O `gradlew.bat` também foi ajustado para aceitar caminhos com espaços e `&`.

## 6. Iniciar a API com IA real

Configure uma chave da API OpenAI no ambiente do terminal. A aplicação lê `OPENAI_API_KEY`. A chave deve ficar fora do código e do repositório, conforme a [documentação oficial de autenticação](https://developers.openai.com/api/reference/overview).

Este exemplo solicita a chave sem exibi-la durante a digitação. Escolha uma senha aleatória distinta, de pelo menos 32 caracteres, para a API local. Habilite a integração de IA apenas se desejar consumir a API externa; chamadas reais podem gerar custo.

```powershell
$apiKeyInput = Read-Host 'Chave da API OpenAI' -AsSecureString
$env:OPENAI_API_KEY = [System.Net.NetworkCredential]::new('', $apiKeyInput).Password
$tokenInput = Read-Host 'Token privado da API local' -AsSecureString
$env:BUDGETING_API_TOKEN = [System.Net.NetworkCredential]::new('', $tokenInput).Password
$env:BUDGETING_AI_ENABLED = 'true'
.\gradlew.bat bootRun --args="--spring.profiles.active=local"
```

O perfil `local` usa **H2 em arquivo** e guarda os dados na pasta `data`, preservando-os após reiniciar. Essa pasta está no `.gitignore`.

A aplicação atende em `http://localhost:8080`. Aguarde `Started BudgetingApplication` antes de enviar requisições. Para encerrar, pressione `Ctrl+C` no terminal da aplicação.

Para gerar e executar um JAR:

```powershell
.\gradlew.bat bootJar
java -jar build/libs/budgeting-0.0.1-SNAPSHOT.jar --spring.profiles.active=local
```

### Alternativa com MySQL

Com Docker em execução, o token da API e as variáveis `MYSQL_ROOT_PASSWORD` e `MYSQL_PASSWORD` configuradas com senhas aleatórias próprias:

```powershell
.\gradlew.bat bootRun
```

Sem o perfil `local`, o suporte Docker Compose do Spring Boot usa `compose.yml` para iniciar o MySQL e configurar a conexão. O arquivo mantém a porta local `127.0.0.1:3307` e exige credenciais novas fornecidas pelo ambiente. O volume `transaction_data` conserva os dados. Esse banco é separado do H2 local.

## 7. Testar manualmente

Deixe a aplicação aberta e use outro terminal na raiz do projeto. Carregue o mesmo
token local de forma privada:

```powershell
$tokenInput = Read-Host 'Token privado da API local' -AsSecureString
$env:BUDGETING_API_TOKEN = [System.Net.NetworkCredential]::new('', $tokenInput).Password
```

 Os exemplos usam `curl.exe` para evitar a ambiguidade do comando `curl` em algumas versões do PowerShell.

### Criar uma transação

O arquivo `examples/transacao-valida.json` contém:

```json
{
  "description": "Compra no mercado",
  "category": "GROCERIES",
  "amount": 4990
}
```

Envie:

```powershell
curl.exe -i -X POST http://localhost:8080/transactions -H "X-API-Token: $env:BUDGETING_API_TOKEN" -H "Content-Type: application/json" --data-binary "@examples/transacao-valida.json"
```

O resultado esperado é HTTP 201 e um objeto com `id`, `category`, `description` e `amount`. O identificador varia a cada criação.

**4990 centavos = R$ 49,90.** Envie `4990`, não `49.90`. A resposta REST também usa centavos. Essa unidade é a mesma no banco e nas ferramentas; a resposta falada pode expressar o valor em reais.

### Consultar uma categoria

```powershell
curl.exe -i -H "X-API-Token: $env:BUDGETING_API_TOKEN" http://localhost:8080/transactions/GROCERIES
```

A API devolve HTTP 200 e uma lista. Se não houver registros da categoria, a lista será `[]`. O endpoint não garante uma ordenação específica.

### Conferir a validação

`examples/transacao-invalida.json` contém uma transação com valor zero:

```powershell
curl.exe -i -X POST http://localhost:8080/transactions -H "X-API-Token: $env:BUDGETING_API_TOKEN" -H "Content-Type: application/json" --data-binary "@examples/transacao-invalida.json"
```

O resultado esperado é HTTP 400 com a mensagem sobre o valor positivo. Consulte a categoria novamente: a tentativa inválida não deve acrescentar um registro.

### Enviar um áudio

Grave um comando curto, como “Gastei 49 reais e 90 centavos no mercado”, e substitua o caminho abaixo pelo seu arquivo:

```powershell
curl.exe --fail-with-body -X POST http://localhost:8080/transactions/ai -H "X-API-Token: $env:BUDGETING_API_TOKEN" -F "file=@C:\audios\comando.m4a;type=audio/mp4" --output resposta.mp3
```

Se o comando terminar com sucesso, abra `resposta.mp3` em um reprodutor. Depois, consulte `/transactions/GROCERIES` para conferir o registro. Em caso de erro HTTP, examine a mensagem devolvida antes de tentar abrir o arquivo como áudio.

Há gravações herdadas do laboratório em `src/test/resources/audio`. Para usar uma, troque o argumento por `-F "file=@src/test/resources/audio/recording-1.m4a"`. A interpretação e a qualidade da voz dependem do provedor real.

Para consultar por voz, grave “Liste meus gastos com farmácia”. O modelo deverá solicitar a ferramenta de consulta e receber os registros de `PHARMA`.

O campo multipart deve se chamar `file`. A API limita cada arquivo a 20 MB e responde com `Content-Type: audio/mpeg` no sucesso. Reenviar um comando de criação pode gerar outro registro: este projeto não implementa deduplicação.

## 8. Arquitetura e principais funções

```text
src/main/java/dio/budgeting/
├── BudgetingApplication.java
├── domain/                  # Modelo, regras e contrato de persistência
├── application/             # Casos de uso, entradas e saídas
└── infrastructure/
    ├── http/                # REST, conversões e tratamento de erros
    └── persistence/         # Entidade JPA e implementação do repositório
```

### Domínio

**`Transaction`** representa a transação. Seus construtores validam descrição, valor e categoria. O construtor com identificador é usado ao reconstruir dados do banco e aplica as mesmas regras. Os atributos finais preservam o estado validado.

**`TransactionId`** encapsula um UUID. **`Category`** define as categorias. **`TransactionRepository`** declara `save(...)` e `findAllByCategory(...)`, permitindo ao domínio trabalhar sem conhecer o banco concreto.

**`InvalidTransactionException`** comunica que os dados violam uma regra da transação, distinguindo uma entrada inválida de falhas técnicas.

### Aplicação

**`PersistTransactionUseCase.execute(...)`** recebe `PersistTransactionInput`, constrói uma transação válida, solicita a persistência e devolve `TransactionOutput`. `@Tool` disponibiliza esse método ao modelo quando ele é registrado no `ChatClient`.

**`ListTransactionsByCategoryUseCase.execute(...)`** recebe a categoria, consulta o repositório e transforma os resultados em objetos de saída. Também é uma ferramenta.

Os records `PersistTransactionInput` e `TransactionOutput` transportam dados do caso de uso. `@ToolParam` descreve os parâmetros para a IA; essa descrição ajuda o modelo, mas não substitui a validação Java.

### Infraestrutura HTTP

**`TransactionController.createTransaction(...)`** converte o JSON em uma entrada de aplicação e chama a criação.

**`readTransactions(...)`** recebe a categoria pelo endereço e chama a consulta.

**`transcribe(...)`** coordena o fluxo de voz: usa `TranscriptionModel`, envia o texto ao `ChatClient` e passa a resposta ao `TextToSpeechModel`. O nome foi mantido da base; o método faz mais do que somente transcrever.

No construtor, `defaultSystem(...)` carrega `prompts/system-message.st`; `defaultTools(...)` registra os dois casos de uso. `prompt().user(...).call().content()` envia a mensagem e obtém o texto final, incluindo as interações de ferramentas administradas pelo Spring AI.

**`ApiExceptionHandler`** converte falhas de validação em respostas JSON. Também trata JSON inválido, categoria desconhecida e problemas básicos no envio de arquivos.

### Persistência

**`TransactionEntity`** representa a tabela JPA. `from(...)` converte o domínio para a entidade e `toDomain()` faz o caminho inverso.

**`JpaTransactionRepository`** implementa o contrato do domínio e delega a `TransactionEntityRepository`. Essa interface Spring Data fornece operações de banco e a consulta por categoria.

Assim, o caso de uso depende de uma abstração, enquanto a infraestrutura cuida de H2, MySQL e Hibernate.

## 9. O que os testes demonstram

Verificação realizada em 05/11/2026, com JDK 25.0.5 e Gradle 9.4.1:

| Verificação | Resultado |
| --- | --- |
| `test` | 32 testes aprovados, sem falhas, erros ou testes ignorados. |
| `bootJar` | JAR executável gerado com sucesso. |
| HTTP no JAR com perfil local | Criação 201, rejeição de valor zero 400 e consulta 200. |
| Reinício com H2 em arquivo | Registro preservado com o mesmo identificador e valor. |
| Provedor real / MySQL | Não executados nesta verificação. |

O teste do JAR usou uma chave fictícia e um endereço de provedor local indisponível, exercitando somente os endpoints REST que não chamam IA. A aplicação foi encerrada após a conferência.

- **`TransactionTest`:** campos obrigatórios, valores não positivos, limites de descrição, normalização e validação dos construtores.
- **`PersistTransactionUseCaseTest`:** entrada inválida não chama o repositório, ferramenta não contorna as regras e centavos mantêm precisão inteira.
- **`TransactionApiTest`:** criação e consulta HTTP, rejeição de dados inválidos, persistência JPA/H2 e fluxo de áudio com o provedor simulado.
- **`BudgetingApplicationTests`:** inicialização do contexto Spring com a configuração de teste.

No teste de áudio, a transcrição, a escolha da ferramenta e os bytes de voz são respostas previamente definidas. O `ChatClient`, o processamento de Tool Calling, os casos de uso, as validações e a persistência são executados de verdade. O servidor simulado é ligado apenas nos testes.

Isso verifica a integração do código, mas **não mede a qualidade de uma transcrição real, a decisão de um modelo real ou a qualidade de um MP3 real**. A verificação ao vivo exige chave e acesso aos modelos. Nenhuma chamada paga foi feita na preparação desta entrega.

Os exemplos originais terminados em `IT` foram preservados e separados dos testes padrão. Para executá-los deliberadamente com chave e provedor real:

```powershell
.\gradlew.bat integrationTest
```

Essa tarefa pode consumir a API e gerar cobrança na conta do provedor. Ela testa os exemplos originais de chat, ferramentas matemáticas, transcrição e voz. O teste manual de `/transactions/ai` é o roteiro para conferir o fluxo real da aplicação.

## 10. Aprendizados e apresentação

O projeto exercita estes conceitos:

1. Spring Boot organiza a aplicação e fornece dependências aos componentes.
2. Spring AI conecta áudio para texto, chat com ferramentas e texto para áudio.
3. Uma função anotada com `@Tool` continua precisando respeitar as regras do domínio.
4. Validar ao construir a transação protege o HTTP e a integração com IA.
5. Centavos inteiros evitam conversões imprecisas para ponto flutuante.
6. Um provedor simulado permite verificar o código sem depender da disponibilidade do modelo.
7. Testes locais e testes com o provedor real demonstram coisas diferentes; a documentação precisa dizer quais foram executados.

Para estudar, comece em `TransactionController`, acompanhe `PersistTransactionUseCase`, leia as regras de `Transaction` e siga até `JpaTransactionRepository`. Execute os testes e envie os exemplos válido e inválido.

Uma apresentação pode seguir este roteiro:

> A base já fazia transcrição, Tool Calling e geração de voz. Minha evolução concentra a validação no domínio, antes da persistência. Uma transação inválida é rejeitada independentemente de vir de JSON ou de uma ferramenta solicitada pela IA. Os testes conferem as regras e a integração com banco, incluindo um fluxo de áudio com o provedor simulado.

Antes de apresentar, execute os exemplos e explique com suas próprias palavras por que a validação está no domínio e quais etapas dos testes foram simuladas.

## 11. Referências

- [Base Spring AI da DIO no commit utilizado](https://github.com/digitalinnovationone/dio-spring-boot-learning-track/tree/9add4345f9f0f75e1a02dcd557c627fdf6187ff7/05-spring-ai).
- [Trilha completa e arquitetura compartilhada](https://github.com/digitalinnovationone/dio-spring-boot-learning-track).
- [Documentação do ChatClient](https://docs.spring.io/spring-ai/reference/api/chatclient.html).
- [Documentação de Tool Calling](https://docs.spring.io/spring-ai/reference/api/tools.html).
- [Autenticação na API OpenAI](https://developers.openai.com/api/reference/overview).

As páginas atuais do Spring AI podem descrever versões posteriores à milestone deste projeto. A compilação e os testes usam as versões fixadas em `build.gradle`.
