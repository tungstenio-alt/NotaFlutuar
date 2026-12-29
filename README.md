# Nota Flutuar

Aplicativo Android nativo **minimalista, 100% offline, criptografado e de código aberto (MIT)** para criar e editar notas que **flutuam sobre outros aplicativos**.

Livre para baixar, usar, estudar e modificar.

---

## Download (APK pronto para instalar)

Baixe diretamente o APK compilado e assinado:

- **[NotaFlutuar-v1.0.0.apk](https://github.com/tungstenio-alt/NotaFlutuar/raw/main/releases/NotaFlutuar-v1.0.0.apk)** (Android 8.0+ / API 26–35 • ~116 KB)

> **Instalação:** após baixar o `.apk`, toque nele no celular e autorize a instalação de apps desconhecidos se solicitado. Ao abrir, conceda a permissão de sobreposição (**Exibir sobre outros apps**) e, no Android 13+, a permissão de notificação.

---

## Recursos

- **Nota flutuante sobre telas (`SYSTEM_ALERT_WINDOW`)**
  - **Modo Janela moderna sem barra superior:** texto limpo alinhado direto ao lado dos **3 pontos (`⋮`)** no canto superior esquerdo, **`—`** e **`✕`** no canto superior direito, data/hora discreta no canto inferior esquerdo, **`✓`** ao editar e alça de redimensionamento ao concluir.
  - **Redimensionamento livre:** arraste **qualquer borda** (esquerda, direita ou inferior) ou o **canto inferior direito** para ajustar largura e altura livremente.
  - **Puxar da lateral ou Bolha flutuante:** escolha entre a **Aba Lateral** (puxe da borda da tela para abrir) ou a **Bolha** circular arrastável.
  - **Menu `⋮` (3 pontos):**
    - **7 cores suaves:** Preto puro, Grafite, Cinza suave, Azul névoa, Amarelo suave, Areia e Branco suave.
    - **Opacidade do fundo:** `100%`, `75%`, `50%` e `25%` (mantendo texto e ícones legíveis).
    - **Tamanho da fonte:** Pequena (`13sp`), Média (`16sp`) e Grande (`20sp`).
    - **Modo recolhido:** alternância entre **Lateral** e **Bolha**.
    - **Idiomas em tempo real:** **Português (PT)**, **English (EN)** e **Español (ES)**.
    - **Ações rápidas:** navegar entre notas (`◀` / `▶`), **Copiar**, **Título** e **`+ Nova`**.
- **Notificações**
  - Notificação discreta persistente para **Mostrar/Ocultar**, **Nova** e **Parar**.
  - Opção para **fixar qualquer nota na barra de notificações** e ocultar/exibir a prévia.
- **Segurança & Privacidade (100% Offline)**
  - **Criptografia AES-256-GCM** em repouso com chave protegida no **Android Keystore** (`CryptoHelper`).
  - **Zero permissão de `INTERNET`**, sem anúncios, sem rastreadores e sem nuvem (`allowBackup="false"`, `fullBackupContent` e `dataExtractionRules` bloqueando backups automáticos).
  - Exportação e importação de **backup local em JSON** via Storage Access Framework.

---

## Permissões declaradas

| Permissão | Motivo |
|---|---|
| `SYSTEM_ALERT_WINDOW` | Exibir a nota flutuante, bolha ou aba lateral sobre outros apps |
| `FOREGROUND_SERVICE` | Manter a nota flutuante ativa em segundo plano |
| `FOREGROUND_SERVICE_SPECIAL_USE` | Exigida no Android 14+ para serviço de sobreposição |
| `POST_NOTIFICATIONS` | Exibir a notificação de controle no Android 13+ (opcional) |
| `br.com.notaflutuar.permission.INTERNAL_BROADCAST` | Permissão `signature` interna para proteger broadcasts do próprio app |

---

## Como compilar do zero

Requisitos: **Android SDK** (`build-tools/35.0.0`, `platforms/android-35`), **JDK 11+**, `zip` e `keytool`.

```bash
export ANDROID_HOME=/opt/android-sdk
./build.sh
```

O APK assinado (esquemas v2 e v3) será gerado em `build/NotaFlutuar-v1.0.0.apk`.

---

## Pagar um pão (Apoio opcional)

O **Nota Flutuar** é **100% gratuito e open source** — você nunca precisa pagar nada para usar, baixar ou modificar.

Se este aplicativo ajudou no seu dia a dia e você quiser **pagar um pão** opcionalmente para apoiar o projeto:

- **GitHub Sponsors / Doação:** *(adicione aqui sua chave Pix, link do Ko-fi, Buy Me a Coffee ou GitHub Sponsors)*

---

## Contribuição

Projeto desenvolvido com a contribuição de **Gemini** (IA do Google) para arquitetura, código, interface minimalista, segurança (AES-256-GCM) e traduções (PT / EN / ES).

---

## Licença

Distribuído sob a licença **MIT** — livre para usar, copiar, modificar e distribuir. Veja [LICENSE](LICENSE).
