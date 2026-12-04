# CLAUDE.md: regras do projeto Old World (oldworld)

O histórico completo (cada história, decisões do usuário, detalhes de implementação e o porquê) está em **`docs/history.md`**. Leia a entrada do sistema que for mexer antes de começar. Ao terminar uma história, registre a entrada nova lá, não aqui.

## Sobre o usuário

- Fala **português (Brasil)**. Responda sempre em português.
- **Iniciante em modding.** Explique o *porquê* das mudanças de forma curta e didática. Comente o código em português.
- Quer ir **passo a passo**: uma coisa pequena funcionando antes da próxima. Não adicione sistemas grandes sem ele pedir.
- Commit só quando ele pedir (um commit por história, mensagem em inglês). Ele cuida do GitHub pelo IntelliJ.

## Projeto

- Mod **Fabric** para **Minecraft Java 26.3** (nomes oficiais da Mojang, sem ofuscação), Java 25. Inspirado no Millénaire: vilas de NPCs que constroem, trabalham e crescem.
- O `JAVA_HOME` do sistema é o JDK 17; o `gradle.properties` aponta `org.gradle.java.home` para o JDK 25.
- O mod se chamava **Village Mod** (`villagemod`). Saves antigos funcionam pelo `registry/LegacyIds` (apelidos `villagemod:x` -> `oldworld:x`). Bloco ou item novo não precisa de nada lá.
- O projeto NeoForge antigo em `../meumod` é só referência.
- `core/` é lógica pura, **sem nenhum import do Fabric** (facilita um port futuro). O código do loader fica em `world/`, `registry/`, `network/`, `content/`, `client/`.
- Plano das histórias: https://claude.ai/artifact/CdaHT5SxM18Qti7EbyRw24 (o usuário cola a história). Os épicos ficam em `docs/epic_N.md`: leia o do épico antes de começar uma história dele.

## Regras de trabalho

- **Datagen:** blockstates, modelos, traduções, loot tables, receitas e tags são GERADOS em `src/main/generated` pelos providers em `src/client/java/com/oldworld/client/datagen/`. Nunca edite esses JSONs à mão. Rode `gradlew runDatagen` **separado** do `build` (no mesmo comando falhou).
- Toda tradução nova vai em **pt_br e en_us** (no `ModLanguageProvider`).
- Bloco ou item novo entra na aba `oldworld:main` (`ModCreativeTabs`).
- Prefira a Fabric API e código vanilla. **Evite mixins** até ser realmente necessário. Métodos de mixin usam o prefixo `oldworld$`.
- **Testes (client gametests), regras do usuário para todos os agentes:**
  - Rode SÓ o teste da tarefa: `.\gradlew runClientGameTest -Ptests=Builder` (prefixo do nome da classe, vários com vírgula). Sem `-Ptests` roda todos: só antes de commit.
  - Todo teste começa com `if (!GameTests.shouldRun(getClass())) return;`.
  - Todo teste roda acelerado com `world.getServer().runCommand(GameTests.SPEED)` (`tick rate 500`) logo depois de criar o mundo, e espera com `waitFor`/`waitTicks`. **NÃO use `/tick sprint`**: o Fabric roda o servidor junto com o cliente e o sprint fica a 20 ticks/s. A aceleração depende dos mixins do mod de teste (`GameSpeedMixin`, `TestOptionsMixin`).
  - Um teste por tarefa/sistema. Teste novo precisa entrar no `src/gametest/resources/fabric.mod.json`.
  - Os prints ficam em `build/run/clientGameTest/screenshots/`. Use para VERIFICAR mudanças antes de pedir teste ao usuário.
  - Não há mais entidades de morador: a vila tem um número, o **workforce**. Vila de teste pequena: `villages.setBaseWorkforce(village, n)` (vila nova nasce com 10).
  - Testes que fundam pelo marco chamam `GameTests.autoBuildFounding(server)` (vila nova nasce com "construir sozinha" desligado).
- Investigar relato do usuário: `run/logs/latest.log` tem o chat com horário; o `villages.dat` do save dá para ler com Python (NBT com gzip).

## Plantas (prédios)

- Criar, copiar, nomear, agrupar ou renomear plantas: siga a skill `blueprints` (`.claude/skills/blueprints/SKILL.md`).
- Para apontar para um prédio (local de trabalho, futura casa de NPC...), guarde o **número** `Building.id` (a obra tem o mesmo em `ConstructionSite.buildingId`). Nunca o objeto nem planta+canto: o pincel e a melhoria trocam a planta, o número fica.
- Ruas são guardadas em TRECHOS (`RoadNetwork.normalize`, cortadas em todo encontro): uma rua arrastada pode virar vários trechos, então não conte ruas por arraste. Mude a lista só por `Village.addRoad`/`removeRoad`.
- Trocar blocos de obra/limpeza: use `QuietBlocks` (sem avisar vizinhos). `setBlock`/`destroyBlock` normais fazem a outra metade de camas e portas cair no chão como item.

## Armadilhas do 26.3 / deste código

- Nunca crie `ItemStack` em campo `static final` de classes carregadas na inicialização (ex.: `VillagePanels`): o jogo trava com "Components not bound yet". Crie na hora de usar.
- Botões do mouse (SDL): `InputConstants.MOUSE_BUTTON_LEFT` = 1, `MOUSE_BUTTON_RIGHT` = 3.
- GUI: `GuiGraphicsExtractor` (`text`, `centeredText`, `fill`, `outline`), `client.setScreenAndShow`, tela aberta = `client.gui.screen()`. Tipos de entidade vanilla em `EntityTypes`, teclas em `InputConstants` (não há `org.lwjgl.glfw`). `KeyMapping(nome, tecla, categoria)`: `InputConstants.Type.KEYSYM` não existe.
- `RecipeProvider.buildRecipes()` é `public` (o Fabric alarga o acesso): sobrescrever como `protected` não compila.
- A grama saiu da tag DIRT (use também `GRASS_BLOCKS`). `Items.WHITE_BED` não existe; tapete branco = `Blocks.CARPET.white()`.
- O `VILLAGE_CODEC` usa dois grupos, porque o `RecordCodecBuilder` vai só até 16 campos: campo novo vai no 2º grupo, com `optionalFieldOf` para aceitar saves antigos. O `BlueprintLoader` também tem dois grupos: campo novo de planta vai no 2º (`ExtraJson`).
- PowerShell: não use nomes de função curtos como `R`, `C`, `P` (apelidos de comandos ganham da função).
- Edição por script: heredoc do bash com `'''` às vezes não fecha. Escreva o script com a ferramenta Write no scratchpad e rode com Python.

## Convenções

- **Tudo que é nome fica em inglês**: pastas, arquivos, pacotes, classes, métodos, variáveis, ids, chaves de tradução, comandos, mensagens de commit. Ids e arquivos em minúsculas com `_`.
- Em português ficam só o texto que o jogador lê, os comentários e as respostas ao usuário.
- Docs: https://docs.fabricmc.net/ · Wiki: https://wiki.fabricmc.net/

## Melhorias anotadas (NÃO fazer sem o usuário pedir)

- 2+ moradores na mesma obra (reservar passos por trabalhador no `ConstructionPlans.nextAction`).
- Devolver ao baú os blocos removidos numa melhoria.
- Permissão para mudar prioridades (hoje qualquer jogador muda as de qualquer vila).
- Salvar os pinos dos painéis num arquivo de config.
- Fonte de material da vila além da Mina (a decidir com o usuário).
- Do usuário: renomear a pasta do projeto para `old-world` (o remote `origin` já aponta para https://github.com/gustavosiqueira2/old-world).

## Visão de longo prazo (contexto, NÃO implementar agora)

- **Não copie nada do Millénaire** (licença "All Rights Reserved"): nada de código, texturas, plantas ou nomes (ex.: "denier", "Norman"). Use só ideias gerais. Culturas próprias (hoje nomes egípcios provisórios; cada cultura terá a própria lista no épico 9).
- Simulação abstrata das vilas longe do jogador (só contas), materializando blocos e NPCs quando ele chega perto, sem forçar carregar chunks.
- Roteiro: NPC + moeda → vila mínima → construção bloco a bloco → economia → comércio e reputação (alpha) → geração no mundo + simulação abstrata → mais culturas, missões, diplomacia.
- Ficar no **26.3** até o alpha. Não perseguir snapshots.
