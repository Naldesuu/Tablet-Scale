# Tablet Scale

Muda a resolução do Android para a proporção da mesa digitalizadora.

## Gerar o APK
1. Crie um repositório no GitHub e envie o conteúdo deste zip, incluindo a pasta `.github`.
2. Abra a aba **Actions** e espere **Gerar APK** terminar.
3. Baixe **Tablet Scale**, abra o zip e instale o `Tablet Scale.apk`.

## Usar
1. Xiaomi/Redmi: ligue **Depuração USB (configurações de segurança)** nas Opções do desenvolvedor.
2. Inicie o Shizuku e toque em **Liberar acesso** no app. Só é preciso uma vez por instalação.
3. Conecte a mesa e toque em **Detectar mesa**, ou digite a área ativa em cm. Depois toque em **Testar por 15 segundos**.
4. Toque em **Manter** se ficou bom. Sem resposta, a tela volta sozinha.
5. Use **Medir alcance da caneta** antes e depois para comparar.

O botão **Tablet Scale** das Configurações rápidas liga e desliga a resolução salva.

## Corrigir direção e área da caneta
1. Com a mesa conectada e o Shizuku ligado, toque em **Ligar correção**.
2. Segure a mesa como no desenho da **Área da mesa**. Arraste a área com o dedo para mudar de lugar.
   A **Direção automática** acompanha a tela do celular; desligue para escolher à mão. Se a área ficar errada, use **Calibrar pelos cantos**.
   Em **Cursor** dá para mudar cor, formato e tamanho.
3. Desenhe em qualquer app. A pressão continua funcionando.

Se algo der errado, desconecte a mesa ou toque em **Desligar** na notificação: ela volta ao modo normal.

## Botões da mesa e da caneta
1. Com a correção ligada, abra **Configurar botões** e aperte cada um.
2. Escolha o que ele faz: zoom, girar, mover, desfazer, refazer.
   Em **Tecla ou atalho de teclado** dá para usar qualquer tecla, e o **+** junta várias.

Para girar e dar zoom com uma mão: escolha **Segurar e arrastar: girar e zoom** no botão da caneta.

## Emergência
- Volume para baixo durante o teste desfaz a troca.
- Pelo PC: `adb shell wm size reset` e `adb shell wm density reset`.
- Antes de desinstalar o app, toque em **Voltar ao normal**: a resolução é do sistema e não volta sozinha.

A chave `app/mesatela.jks` serve só para uso pessoal. Troque antes de publicar em loja.

## Ponteiro próprio
Em **Cursor**, toque em **Usar um ponteiro do Windows** e escolha um `.cur`, `.ani`, `.png` ou um `.zip` com vários.
Os ponteiros têm autor: não inclua pacotes de outras pessoas dentro do app se for publicá-lo.
