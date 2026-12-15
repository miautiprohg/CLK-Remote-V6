# CLK Remote V6 (Android nativo)

Kotlin + Jetpack Compose + OkHttp. Fala SSAP direto com a LG webOS em `wss://IP:3001`.
Sem Termux/Python/Flask, sem anúncios, sem serviços externos.

## Gerar o APK assinado
Opção A (sem instalar nada): suba esta pasta num repositório GitHub; a aba Actions gera
`CLK-Remote-V6-apk` (APK assinado e verificado com apksigner).
Opção B (local): com JDK 17, Android SDK 36 e Gradle 8.13: `./build.sh` -> `build/CLK-Remote-V6.apk`.

Guarde o arquivo `clk-release.jks`: atualizações futuras precisam da mesma assinatura.
Para usar sua própria senha: CLK_STORE_PASS / CLK_KEY_PASS / CLK_KEYSTORE.

## Uso
1. Instale o APK (permita "fontes desconhecidas") com celular e TV na mesma rede Wi-Fi.
2. Na TV: Configurações > Geral > Dispositivos externos > Conexão de dispositivos móveis > ativar "Ligar via Wi-Fi".
3. Aceite o pareamento na tela da TV. A chave é salva no aparelho.
4. "Alterar IP / TV" muda o IP (padrão 192.168.1.225) e permite colar o `client_key` do `clk-tv.json` do V5.
