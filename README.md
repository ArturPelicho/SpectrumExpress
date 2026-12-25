# SpectrumExpress

App Android para analisar redes, ruído rádio e vibração.

**[Descarregar o APK mais recente](https://github.com/ArturPelicho/SpectrumExpress/releases/latest/download/SpectrumExpress.apk)** (Android 8 ou superior)

<img src="https://raw.githubusercontent.com/ArturPelicho/SpectrumExpress/capturas/8_rapido.png" width="270" alt="Separador SDR em modo de simulação, com rampas LoRa no waterfall">

Captura em modo de simulação, tirada no emulador.

| Separador | O que mostra | De onde vem |
|---|---|---|
| Wi-Fi | Waterfall por frequência em 2,4, 5 e 6 GHz, canal mais livre, tipo provável | Pesquisas Wi-Fi do Android |
| Bluetooth | Waterfall por dispositivo, fabricante, tipo provável, localizador sonoro | Anúncios BLE e procura clássica |
| Móvel | Células 2G a 5G, banda, frequência e sinal | Modem do telemóvel |
| Vibração | FFT, harmónicos, rpm, RMS, velocidade, fontes separadas | Acelerómetro, giroscópio, microfone, magnetómetro |
| SDR USB | Espectro real de 24 a 1766 MHz, deteção de LoRa (BW e SF), pausas e período | Pen RTL-SDR por OTG ou servidor `rtl_tcp` |
| Info | Limites de cada modo, procurar e instalar updates | Releases deste repositório |

## Limites

- O rádio do telemóvel não ouve os 433 nem os 868 MHz. Para isso é preciso uma pen RTL-SDR e a app [Rtl-sdr driver](https://f-droid.org/packages/marto.rtl_tcp_andro/).
- O Android não dá acesso ao espectro bruto de Wi-Fi e Bluetooth. O waterfall de Wi-Fi é reconstruído a partir das redes detetadas.
- O tipo de fonte é uma sugestão, não uma identificação.
- Os níveis do SDR são relativos (dBFS).

## Compilar

`./gradlew assembleRelease`, com o SDK do Android e o JDK 17. Cada envio para `main` corre os testes, abre a app num emulador e publica uma versão nova.

## Chave de assinatura

A chave está num rascunho de release chamado «NÃO PUBLICAR: chave de assinatura», visível só para quem tem escrita no repositório. Não o publiques nem apagues. Para a passar para os segredos do GitHub, cria `KEYSTORE_B64` (o ficheiro `release.jks` em base64) e `KEYSTORE_PASSWORD`.
