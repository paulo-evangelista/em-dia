# Em dia

Widget para Android 12 ou mais recente com Google Play Services. Veja as tarefas de hoje e as atrasadas em uma pilha de cartões. Deslize na vertical para trocar de tarefa ou toque no ✓ para concluir pelo widget.

<p>
  <img src="previews/escuro-4x1.png" width="225" alt="Widget escuro em 4 por 1">
  <img src="previews/widget.png" width="225" alt="Pilha de cartões em 4 por 2">
  <img src="previews/mensal.png" width="225" alt="Tarefas ativas, próximas e previsão mensal">
</p>

[Baixar o APK](https://github.com/paulo-evangelista/em-dia/releases/latest) · [Ver todas as telas](previews/)

O APK publicado permite testar o widget sem conta. A sincronização depende de autorização no projeto Google Cloud associado à assinatura do APK. Para usar seu próprio projeto, compile o app e configure o cliente OAuth Android com a assinatura da sua compilação.

O Google Tasks é a origem das [tarefas exibidas na grade do Google Agenda](https://developers.google.com/workspace/tasks/reference/rest/v1/tasks). O app não acessa eventos, o calendário local ou o Drive.

## Experimentar sem conta

Abra o menu **⋮ → Criar tarefa de teste** para colocar o cartão 📌 Regar as plantas (teste) no início da pilha. Se o widget ainda não estiver na tela inicial, toque em **⋮ → Configurações → Adicionar widget**. O teste só existe neste aparelho e não é enviado ao Google. Toque no ✓ do cartão ou em **Remover tarefa de teste** no app para apagá-lo.

## Conectar a conta

1. Para uma conta só, abra o [modo Pessoal do Google Auth Platform](https://console.cloud.google.com/auth/overview/personal) com a conta que vai usar no telefone. Crie um cliente **Android**. O [modo Pessoal](https://support.google.com/cloud/answer/15544987) fica limitado ao criador e não pode ser alterado para externo depois.
2. No mesmo projeto, ative a [Google Tasks API](https://console.cloud.google.com/apis/library/tasks.googleapis.com).
3. Use os dados abaixo no [cliente OAuth Android](https://console.cloud.google.com/auth/clients). Se o projeto já estiver configurado como externo em teste, adicione o próprio e-mail em Público-alvo → Usuários de teste. Nesse modo, a [autorização expira a cada sete dias](https://support.google.com/cloud/answer/15549945). Em Acesso a dados, selecione o escopo do Google Tasks se solicitado.
4. Instale o APK, abra **Em dia**, toque em **⋮ → Conectar conta Google** e autorize a leitura e edição das tarefas. Escolha o tema claro ou escuro do cartão e toque em **⋮ → Configurações → Adicionar widget**. Também é possível pressionar a tela inicial e procurar por Em dia em Widgets.
5. Para testar com sua conta, crie uma tarefa para hoje no Agenda. Toque em **⋮ → Sincronizar agora** no app. Toque no ✓ do cartão e confira a conclusão no Google Tasks.

| Campo | Valor para sua compilação |
| --- | --- |
| Pacote | `br.com.emdia.widget` |
| SHA-1 | Use o SHA-1 da variante desejada em `./gradlew :app:signingReport` |
| Escopo | `https://www.googleapis.com/auth/tasks` |

O Google Play Services identifica o app pelo pacote e pela assinatura. Não coloque uma chave de API, segredo ou arquivo JSON no projeto. As variantes `personal` e `debug` usam por padrão o certificado de desenvolvimento em `~/.android/debug.keystore`. Se trocar de máquina, chave ou assinatura de distribuição, confira o novo SHA-1 com `./gradlew :app:signingReport` e cadastre o cliente correspondente.

## Tela inicial

**Ativas** mostra tarefas de hoje e atrasadas. **Próximas** lista as tarefas com data futura em ordem cronológica. Toque no emoji ou no título para escolher um emoji. O ✓ conclui uma tarefa ativa. O menu ⋮ reúne as ações de conta, sincronização e teste, além do acesso às configurações do widget.

## Repetições mensais

O [Google Tarefas](https://support.google.com/tasks/answer/12132599?hl=pt-BR) pode mostrar a próxima ocorrência na lista somente na data marcada. A [API pública](https://developers.google.com/workspace/tasks/reference/rest/v1/tasks) não fornece a regra de repetição. O app busca todas as tarefas abertas com data que o Google disponibiliza, sem limite de dias futuros.

Use **⋮ → Repetições mensais** e informe o título e o dia do mês. A tela **Próximas** passa a indicar uma **Previsão mensal** para a próxima data futura. Os meses sem aquele dia são pulados. A tarefa real substitui a previsão se o título e a data coincidirem, independentemente da lista. O app ignora diferenças entre maiúsculas e minúsculas. Tarefas distintas com o mesmo título e dia podem corresponder à mesma previsão. Apenas as tarefas reais de hoje ou atrasadas e o cartão de teste aparecem no widget.

Toque no título da previsão para editá-la ou removê-la. Toque no emoji para mudar o ícone local. A previsão fica neste aparelho e é apagada ao desconectar a conta. Se mudar ou encerrar a série no Google, ajuste a previsão no menu também. Quando há previsões, o app consulta diariamente as conclusões dos últimos três meses e guarda a data da última ocorrência correspondente. O histórico ajuda a omitir uma ocorrência concluída antecipadamente. Não é possível concluir uma previsão ou alterar a série do Google por ela.

## Comportamento

- O widget inicia em **4 × 2**. Para usar **4 × 1**, mantenha o dedo no widget e arraste a borda inferior uma linha para cima. O Android escolhe o layout pela altura disponível. Os botões 4 × 1 e 4 × 2 no app mudam a prévia. O modo escuro usa fundo `#111111`.
- Deslize o dedo para cima ou para baixo sobre a pilha para folhear os cartões. O prazo aparece em verde para hoje e em vermelho para tarefas atrasadas. O contador indica a posição na pilha. Toque no cartão para abrir o app com a tarefa em destaque. Títulos muito longos podem ser abreviados, principalmente no modo compacto.
- Exibe tarefas abertas de todas as listas com data programada até hoje, da mais antiga à mais recente. Tarefas sem data e futuras ficam fora. O dia é o indicado pelo campo `due` da API, sem converter meia-noite UTC para a véspera. A API não expõe o horário.
- Ao tocar no ✓, a tarefa sai do widget. O app guarda a conclusão no aparelho até o Google confirmar. Antes de enviar, o app confere se a data ainda é a mesma. O envio usa [PATCH](https://developers.google.com/workspace/tasks/reference/rest/v1/tasks/patch) apenas com o campo `status` e verifica a versão da tarefa com `If-Match`. Sem conexão, o envio aguarda a rede. Ao desconectar, os dados locais são apagados, incluindo envios pendentes.
- A atualização periódica usa WorkManager a cada 15 minutos, sujeita à bateria e à rede. Ao mudar o dia, o widget recalcula as tarefas em cache. A tela do app exibe o estado da sincronização e permite atualizar manualmente.
- A prévia nas configurações é ilustrativa. O widget na tela inicial fica vazio sem conexão inicial ou sem pendências. Títulos, datas, identificadores, conta e fila ficam no armazenamento privado do app. O token é obtido do Google Play Services e não é gravado pelo app.

## Emoji na descrição do Google Tasks

Sem marcador válido, o app mostra 📌 e não faz nenhuma gravação automática. Marcadores existentes, inclusive os de versões anteriores, são respeitados. Para definir o emoji diretamente no Google Tasks, coloque em uma linha própria o marcador `emdia:[1F331]` para 🌱 ou `emdia:[1F469-1F3FD-200D-1F4BB]` para 👩🏽‍💻. Os códigos são os pontos de código Unicode em hexadecimal, separados por hífen.

Ao escolher o emoji no app, ele aparece imediatamente no aparelho. A escolha aguarda o envio se não houver rede. A sincronização busca a versão atual de cada tarefa, troca só o conteúdo entre os colchetes de um marcador válido ou adiciona uma linha ao final da descrição. O [PATCH usa If-Match com o ETag lido](https://developers.google.com/workspace/tasks/performance). Se houver conflito, a próxima tentativa usa a descrição mais nova. A descrição inteira não fica em cache. A tarefa de teste é local.

Se a descrição não comportar a tag, já contiver marcadores ambíguos ou se a tarefa não aceitar edição, o emoji fica no aparelho e a lista identifica que não houve sincronização. As escolhas locais confirmadas pelo Google deixam a fila de envio. Alterações feitas no Google Tasks passam a aparecer após a próxima sincronização.

## Desenvolvimento

Abra esta pasta no Android Studio. Para compilar no terminal do Mac com o JDK instalado pelo Studio, execute

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew assemblePersonal assembleDebug testDebugUnitTest lintDebug
./gradlew connectedDebugAndroidTest
```

O APK para uso pessoal fica em `app/build/outputs/apk/personal/app-personal.apk`. A variante `personal` desativa a depuração e usa a mesma assinatura da variante `debug` desta máquina. A versão debug é para os testes no emulador. Os testes instrumentados usam dados fictícios e devem ser executados em um emulador dedicado sem configuração pessoal. O código das amostras de teste não integra o APK do app.
