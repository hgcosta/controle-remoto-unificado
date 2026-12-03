# Controle Unificado — TV Samsung + Fire TV Stick

App Android que junta, numa tela só, o controle da **TV Samsung** e o do **Fire TV Stick**.

## O que cada botão controla

| Botão | Vai para |
|---|---|
| Energia (toque) | TV Samsung (liga pelo Wi-Fi via Wake-on-LAN se estiver em standby) |
| Energia (segurar) | Desliga a TV **e** põe o Fire TV para dormir |
| Entrada (source), Volume +/−, Mudo | TV Samsung (sem TV pareada, o volume vai para o Fire TV via HDMI-CEC) |
| Lua (dormir), Teclado, Microfone, ⏪ ⏯ ⏩, Engrenagem, aba Apps | Fire TV |
| Setas, OK, Voltar, Início, Menu, CH +/−, Números | O aparelho escolhido no seletor **Fire TV / TV Samsung** |

O microfone usa o reconhecimento de voz do celular (pt-BR) e digita o texto no campo aberto no Fire TV (por exemplo, a busca).

## Como o app se sincroniza com cada aparelho

### Fire TV Stick (ADB pela rede)
1. No Fire TV: **Configurações › Meu Fire TV › Sobre** e clique 7 vezes no nome do aparelho.
2. **Meu Fire TV › Opções do desenvolvedor** e ative **Depuração ADB**.
3. Anote o IP em **Sobre › Rede**.
4. No app, em **Ajustes**, digite o IP e toque em **Conectar / Parear**.
5. Na TV aparece *"Permitir depuração USB?"*: marque **Sempre permitir deste computador** e toque em **OK**.

O app gera um par de chaves RSA próprio. Depois que o Fire TV autoriza a chave, as próximas conexões acontecem sozinhas.

### TV Samsung (Tizen, modelos de 2016 em diante)
1. Com a TV ligada, digite o IP dela em **Ajustes** e toque em **Parear com a TV**.
2. Na TV, escolha **Permitir**. O app salva o token de acesso e o MAC da TV.
3. Para ligar a TV pelo app, ative na TV **Geral › Rede › Configurações especialista › Ligar com celular**.

O botão **Procurar na rede** encontra os dois aparelhos automaticamente (a TV precisa estar ligada e o ADB do Fire TV ativo).

## Como gerar o APK

**Opção A — Android Studio:** abra a pasta do projeto (*File › Open*), espere o Gradle sincronizar e use *Build › Build App Bundle(s) / APK(s) › Build APK(s)*. Ou ligue o celular com depuração USB e clique em ▶ Run.

**Opção B — GitHub (sem instalar nada):** envie esta pasta para um repositório no GitHub. O workflow `.github/workflows/build-apk.yml` compila tudo sozinho. Na aba **Actions**, abra a execução e baixe o artefato **ControleUnificado-apk**.

Para instalar o APK no celular, permita "Instalar apps desconhecidos" para o navegador ou o gerenciador de arquivos.

## Limitações conhecidas
- O celular e os dois aparelhos precisam estar na mesma rede Wi-Fi.
- Cada comando no Fire TV via ADB leva de 0,2 a 0,5 s. Toques rápidos são agrupados para compensar.
- Não dá para mandar a voz direto para a Alexa pelo ADB. Por isso o microfone transforma a fala em texto.
- O `input text` do Android não aceita acentos, então eles são removidos antes de enviar.
- TVs Samsung anteriores a 2016 (protocolo antigo, porta 55000) não são suportadas.

## Estrutura
```
app/src/main/java/br/com/controleunificado/
├── MainActivity.kt              navegação por abas
├── RemoteViewModel.kt           roteamento dos botões entre os dois aparelhos
├── firetv/FireTvController.kt   cliente ADB (dadb), fila de teclas, apps
├── samsung/SamsungTvController.kt  WebSocket da TV (porta 8002/8001), token
├── net/Network.kt               busca na rede e Wake-on-LAN
├── data/Prefs.kt                IPs, token e MAC salvos
└── ui/                          telas Controle, Touchpad, Apps, Ajustes
```
