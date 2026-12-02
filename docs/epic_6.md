# Épico 6: Controle do jogador

Cópia do plano (https://claude.ai/artifact/CdaHT5SxM18Qti7EbyRw24). Se os dois forem diferentes, vale o plano.

Na visão da vila, o jogador passa a **mandar construir**: escolhe o tipo, escolhe a planta de nível 1 e aponta com o mouse onde ela vai ficar. A obra entra na fila da vila e segue as regras de sempre (material de construção da vila, construtor, todo o material antes de começar). A vila continua construindo sozinha o que precisa; o jogador só ganha a palavra.

```
+--------------------------------------------------------------------------+
| [Painel da vila]                                     [Construções]       |
|                                                                          |
|              +- - - - - - - - - - - - - - - - - - -+                     |
|              |  Fantasma branco; vermelho se não pode |                   |
|              |  clique: uma · arraste: várias · ESC |                     |
|              +- - - - - - - - - - - - - - - - - - -+                     |
|                         ^ clicar numa planta                             |
|                  +----------------------+                                |
|                  | Plantas de nível 1   |                                |
|                  | Campo de trigo       |              [Info da          |
|                  | Padaria              |               construção]     |
|                  +----------------------+                                |
| [Inventário]     [Casas] [Trabalho] [Centro]                             |
+--------------------------------------------------------------------------+
```

Os painéis que já existem ficam onde estão; os botões novos ficam embaixo, no centro. É só um esboço: as posições finais se ajustam no jogo.

**Referência visual (mockup):** `docs/ui/village_view_workers.png` (aba Aldeões, Padaria selecionada) e `docs/ui/village_view_structures.png` (aba Estruturas). A barra de baixo tem duas categorias, **Estruturas** (rua, casa, armazém, praça) e **Aldeões** (fazenda, padaria e espaços bloqueados com cadeado), e o card da direita mostra o item selecionado. O mockup completo e clicável fica em https://claude.ai/artifact/9nQwDz3qvk4HitzJXgGhdZ. É uma referência de visual; o que vale para as histórias continua sendo o texto abaixo.

## H6.1 Plantas organizadas por função

**História:** Como desenvolvedor, quero toda planta com nome no padrão `(cultura)_(função)_(nome)`, para a tela saber em qual botão cada uma aparece.

**Pronto quando:**

- [x] As plantas de casa foram renomeadas para `e_house_<nome>` (`small_house` removida; `test_house_1/2` viraram `e_house_simple_1/2`), com o nível no fim quando houver melhorias.
- [x] Cada função corresponde a uma categoria que já existe: `house` = casas, `fac` = trabalho, `center` = centro. O comando `/village blueprints` avisa quando o nome e a categoria da planta não combinam.
- [x] Mundos de teste antigos continuam abrindo: os nomes antigos são trocados pelos novos ao carregar o save.
- [x] O servidor manda para a tela a lista de plantas de nível 1 de cada função, com nome, tamanho e custo.

**Você aprende:** convenção de nomes, migrar dados salvos, mandar listas do servidor para o cliente.

## H6.2 Botões de construção na visão da vila

**História:** Como jogador, quero botões para cada tipo de prédio, para ver o que posso construir sem decorar comandos.

**Pronto quando:**

- [x] A visão isométrica tem uma barra embaixo, no centro, com 3 botões com ícone: **Casas** (`e_house`), **Trabalho** (`e_fac`) e **Centro** (`e_center`).
- [x] Clicar num botão abre um painel com as plantas de nível 1 daquela função: nome, tamanho e o material que ela gasta. Clicar de novo fecha.
- [x] Uma planta que a vila não pode ter agora aparece cinza, com o motivo no tooltip (ex.: "A vila já tem uma praça").
- [x] O painel segue o jeito dos outros: ESC fecha, e ele não atrapalha o inventário nem o painel de construções.

**Você aprende:** botões com ícone, painéis na tela, traduções de interface.

## H6.3 Escolher o lugar com o mouse

**História:** Como jogador, quero ver um fantasma da construção seguindo o mouse, para decidir onde ela fica antes de confirmar.

**Pronto quando:**

- [x] Clicar numa planta do painel entra no **modo posicionar**: um fantasma do prédio segue o mouse no chão (hoje é o contorno dos blocos, como o destaque).
- [x] O fantasma mostra **os blocos da planta com a textura de verdade, mas quase invisíveis** (opacidade bem baixa), e dá para ver o terreno por baixo. O contorno pode continuar por cima.
- [x] O fantasma acompanha o mouse bloco a bloco e fica bem visível na visão de cima, em qualquer zoom e ângulo da câmera.
- [x] O fantasma é **branco**, porque o normal é poder colocar. Ele só fica **vermelho** onde não pode, com o motivo escrito perto do mouse: fora do raio da vila, em cima de outro prédio ou obra, na água ou chão desnivelado demais.
- [x] **Clique esquerdo** confirma; **clique direito** ou **ESC** cancela e volta para o painel.
- [x] As regras de onde pode são as mesmas que a vila usa para escolher terreno sozinha, e o servidor confere de novo antes de aceitar.

**Você aprende:** raio do mouse no mundo (reaproveitando o do destaque), desenhar blocos translúcidos que não existem no mundo, validar no cliente e no servidor.

## H6.4 A obra pedida pelo jogador

**História:** Como jogador, quero que a construção que eu mandei entre na fila e seja feita pelos moradores, para eu participar do crescimento da vila.

**Pronto quando:**

- [x] Confirmar manda o pedido ao servidor, que cria a obra no lugar escolhido.
- [x] Depois de confirmar, até a obra ficar pronta, a visão da vila mostra o **fantasma** dela no lugar: os blocos que ainda faltam, quase invisíveis, para o jogador ver onde ela vai ficar. Conforme o construtor coloca cada bloco, o de verdade toma o lugar do fantasma.
- [x] A obra pedida pelo jogador **passa na frente** das obras que a vila escolheu sozinha, mas segue as regras de sempre: só começa com 100% do material, usa o baú e o construtor da vila.
- [x] Ela aparece no painel de construções com uma marca de "pedida pelo jogador" e, se faltar material, mostra o que falta.
- [x] Enquanto ainda não começou, dá para cancelar pelo painel de informações da construção.
- [x] A vila leva o pedido em conta: não escolhe sozinha outra padaria se o jogador já mandou fazer uma.

**Você aprende:** pacote de pedido do cliente, validação no servidor, prioridade na fila de obras.

## H6.5 Girar a construção (REMOVIDA)

Removida pelo usuário em 2026-11-26: as construções vão se alinhar sempre com as ruas (próximo passo), então o jogador não precisa girar.

## Feito além das histórias (pedidos do usuário durante o épico)

- Fantasma com os blocos de verdade, quase invisíveis; obras mostram o fantasma do que ainda falta.
- Círculo do raio da vila no chão (e o limite onde dá para construir, no modo posicionar).
- Plantas **modulares** (`"modular": true`): o .nbt é o lote inteiro e lotes modulares encostam um no outro; o fantasma tem ímã para encaixar no vizinho.
- **Material de construção** abstrato da vila (10 por obra, ícone de tábua) no lugar dos itens; o menu mostra só o nome e o custo.
- **Segurar e arrastar** para colocar várias construções numa área (a borda da área aparece no chão).
- `/village instantbuild true|false` e `/village give material <n>` para testar.

**Ordem feita:** H6.1 → H6.2 → H6.3 → H6.4.
