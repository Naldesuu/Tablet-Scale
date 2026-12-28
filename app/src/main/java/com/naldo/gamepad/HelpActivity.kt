package com.naldo.gamepad

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView

class HelpActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.style(this)
        val ctx: Context = this
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 18), Ui.dp(ctx, 18), Ui.dp(ctx, 18), Ui.dp(ctx, 28))
        }
        root.addView(Ui.topBar(this, "Ajuda"))

        fun topic(title: String, vararg lines: String) {
            root.addView(Ui.section(ctx, title))
            val c = Ui.card(ctx)
            lines.forEachIndexed { i, l ->
                c.addView(Ui.label(ctx, l, 13f, Ui.TEXT).apply {
                    setPadding(0, if (i == 0) 0 else Ui.dp(ctx, 7), 0, 0)
                    setLineSpacing(0f, 1.1f)
                })
            }
            Ui.addTo(root, c)
        }

        topic("Primeiros passos",
            "1. Permita a sobreposição na tela.",
            "2. Toque em Iniciar gamepad: os botões aparecem por cima de qualquer app.",
            "3. Opcional: ative as teclas reais (Shizuku) para controlar outros apps.")
        topic("Teclas reais com o Shizuku",
            "Instale o app Shizuku e inicie o serviço dele. Android 11 ou mais novo: Depuração sem fio. Mais antigo: cabo USB e o comando que o Shizuku mostra. Repita depois de reiniciar o celular.",
            "Volte aqui e toque em Ativar teclas reais. Toque na tela do jogo uma vez para ele receber o foco do teclado.")
        topic("Barra flutuante",
            "⠿ mover   ✎ editar   ▦ presets   👁 esconder botões",
            "⚙ configurações   — minimizar (vira o ícone 🎮)   ✕ fechar",
            "O ícone minimizado também pode ser arrastado.")
        topic("Modo editar",
            "Arraste no vazio para selecionar vários botões; arraste um selecionado para mover o grupo.",
            "Tam: tamanho · Toque: área de toque (azul) · Tecla: tecla do botão · Pad: botão do controle virtual.",
            "Repetir: repete ao segurar · Ocultar: esconde só os selecionados · ↺ Padrão: restaura o preset.",
            "O layout é salvo separado na vertical e na horizontal.")
        topic("Navegador",
            "Navegador do app com um controle virtual: o jogo enxerga botões e analógicos como um controle de verdade, sem Shizuku.",
            "Na saída Automática, o controle virtual vale dentro do navegador e as teclas valem nos outros apps (veja ⚙ na barra).",
            "⭐ adiciona a página aos favoritos · ⛶ tela cheia · 🎮 inicia o gamepad.")
        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(root) })
    }
}
