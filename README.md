# Athena

Central Android para a [Íris](https://github.com/KillovSky/Iris) 2.0 e superior. Reúne as páginas web do servidor, mensagens, grupos e todas as ações da API.

## O que há no app

| Menu | Conteúdo |
|---|---|
| Início | Estado do servidor e atalhos |
| Páginas da Íris | As 12 páginas do terminal web, já autenticadas, favoritos e endereço livre |
| Athena | Ouvir e responder comandos; editar os comandos do aparelho e os da Íris |
| Mensagens | Texto, arquivos, respostas, reações, fixar e apagar |
| Grupos | Recursos, prefixo, idioma, nome, descrição, convite e membros |
| Console da API | Formulário para cada uma das 47 ações |
| Servidor | Estado, logs, terminal (shell, node, repl) e IPs bloqueados |
| Conexões | Vários servidores, senha cifrada e certificado fixado |

## Requisitos

- Android 6.0 (API 23) ou superior.
- Íris 2.0+ com o plugin `iris/terminal` ativo.
- Node 22.12+ na Íris, para os comandos gravados no servidor e a mídia por caminho (usam `process.getBuiltinModule`).

## Conectando

1. Ative o plugin `iris/terminal` na Íris.
2. No app, informe o endereço (`https://host:3443`, ou `http://host:3000` em rede local), o `yourName` e a `secretKey`.
3. Com certificado autoassinado, o app mostra a impressão SHA-256. Confira no computador antes de aceitar:

```bash
openssl x509 -in caminho/do/certificado.pem -noout -fingerprint -sha256
```

## A Athena como parceira

Em **Athena → Começar a ouvir**, o app abre uma conexão Socket.IO com a Íris e responde aos comandos, também com a tela fechada. Uma notificação fixa indica que está ativa e permite parar. É preciso ter a senha salva na conexão.

| Comando | O que faz |
|---|---|
| `!atmenu` | Lista os comandos |
| `!atping` | Reage e responde |
| `!atenv` | Mostra os dados da mensagem |
| `!atgrupo` | Resumo do grupo |
| `!atapi <ação> {json}` | Qualquer ação da API (somente donos) |

Os comandos criados em **Meus comandos** podem enviar mídia (URL ou caminho no servidor, até 16 MB) e rodar JavaScript no aparelho. Linhas `---` no texto separam respostas sorteadas, e os ajustes permitem limitar o intervalo entre comandos. O texto aceita `{{user}}`, `{{sender}}`, `{{group}}`, `{{text}}`, `{{args}}`, `{{prefix}}` e `{{command}}`. “Somente administradores” vale para admins do grupo e para os donos.

As regras são as dos parceiros: mensagens do próprio número são ignoradas, a não ser com `fromMe` ligado nos ajustes, e toda resposta começa com um caractere invisível (U+200B) para não acionar outro bot.

O Android pode suspender a rede de apps em segundo plano. Se as respostas atrasarem, use **Permitir execução em segundo plano**. A Athena mantém o processador ativo enquanto ouve, o que consome bateria.

## Comandos gravados na Íris

Em **Comandos na Íris**, o app edita o arquivo do plugin `iris/dynamic-commands`. A Íris não tem uma rota própria para isso, então ele é lido e gravado por um script fixo enviado ao `/exec` no modo `node`. A gravação é recusada se o arquivo mudou desde a leitura, e a versão anterior fica em `.bak`. A Íris aplica a mudança em até 30 segundos.

O campo “código” só roda se `dynamicCommands.allowCode` estiver ligado no servidor.

## Segurança

- Quem tem a senha da Íris tem acesso total ao computador dela: o modo `node` do terminal não passa pela lista de comandos permitidos do shell.
- Fora de uma rede confiável, use HTTPS.
- Senhas salvas são cifradas com o Android Keystore e ficam fora do backup.

## Compilando

A cada push, o GitHub Actions ([android.yml](.github/workflows/android.yml)) testa e gera o APK de depuração, disponível nos artefatos da execução. Na branch principal, se ainda não existir a release `v<versionName>`, o workflow a cria com a tag, o APK e as notas do [CHANGELOG](CHANGELOG.md). Para publicar uma nova versão, aumente `versionName` e `versionCode` em `app/build.gradle.kts`.

Cada execução do CI usa uma chave de depuração diferente, o que impede atualizar o app por cima. Para uma assinatura estável, crie em **Settings → Environments** o ambiente `release`, limite **Deployment branches** à branch principal e cadastre nele (não nos segredos do repositório) os valores abaixo. Só o job `assinar` os recebe, e apenas na branch principal. A restrição do ambiente é o que impede outra branch de alterar o workflow e ler os segredos:

| Segredo | Conteúdo |
|---|---|
| `ATHENA_KEYSTORE_BASE64` | `base64 -w0 minha.keystore` |
| `ATHENA_KEYSTORE_PASSWORD` | Senha do keystore |
| `ATHENA_KEY_ALIAS` | Nome da chave |
| `ATHENA_KEY_PASSWORD` | Senha da chave |

### Build local

Precisa de JDK 17, Android SDK 35 e Gradle 8.7. Informe o SDK em `ANDROID_HOME` ou em `local.properties` (`sdk.dir=/caminho/do/sdk`). O Android Studio configura isso ao abrir o projeto.

```bash
gradle wrapper --gradle-version 8.7   # opcional: cria o ./gradlew completo
gradle testDebugUnitTest              # testes do core
gradle assembleDebug                  # app/build/outputs/apk/debug/
gradle lintDebug
```

Para um APK de release assinado, defina `ATHENA_KEYSTORE` (caminho do arquivo), `ATHENA_KEYSTORE_PASSWORD`, `ATHENA_KEY_ALIAS` e `ATHENA_KEY_PASSWORD` e rode `gradle assembleRelease`. Sem `ATHENA_KEYSTORE`, o APK sai sem assinatura e não instala.

### Build sem Gradle

`ANDROID_JAR=/caminho/android.jar tools/build-apk.sh` gera `build/athena-debug.apk` (Android 8+). As ferramentas necessárias estão listadas no início do script.

## Problemas comuns

| Sintoma | O que verificar |
|---|---|
| “Usuário ou senha recusados” | `yourName` e `secretKey`. Tentativas repetidas bloqueiam o IP; libere em **Servidor → Liberar IPs** a partir de outro aparelho |
| “A Íris redirecionou a conexão” | Use o endereço `https://` (porta 3443) |
| “O certificado mudou” | Compare a impressão com o `openssl` antes de aceitar a nova |
| A Athena não responde | Senha salva, prefixo, `fromMe` (para o próprio número) e restrições de bateria |
| Trocou de servidor com a Athena ligada | Pare e comece a ouvir de novo; o serviço mantém a conexão com que iniciou |
| Falha ao ler comandos da Íris | Versão do Node (ver Requisitos) |

## Estrutura

```
app/src/main/java/com/killovsky/athena/
  core/    API, catálogo, comandos e o bot em core/bot (Kotlin puro, sem Android)
  bot/     serviço em segundo plano
  data/    perfis, sessão, Keystore e certificados
  ui/      kit visual e telas
app/src/test/   testes JUnit do core
tools/          verificações contra uma Íris real e build sem Gradle
```

O app usa apenas o framework do Android e a biblioteca padrão do Kotlin. Para verificar o `core` contra o servidor real: `IRIS_DIR=/caminho/da/Iris tools/check.sh`.

## Licença

Veja [LICENSE](LICENSE).
