# CLAUDE.md: contexto do projeto (handoff)

Este arquivo foi escrito pelo Claude no chat do claude.ai, onde o projeto foi planejado, para passar o contexto ao Claude Code. Leia antes de qualquer coisa.

## Sobre o usuário

- Fala **português (Brasil)**. Responda sempre em português.
- **Iniciante em modding** (o nível em Java ainda não está claro). Explique o *porquê* das mudanças de forma curta e didática. Comente o código em português.
- Quer ir **passo a passo**: uma coisa pequena funcionando antes de dar o próximo passo. Não adicione sistemas grandes sem ele pedir.

## Situação atual

- **Migrado de NeoForge para Fabric** em 2026-11-22 (o usuário escolheu o loader mais usado). O projeto NeoForge antigo continua em `../meumod`, só como referência.
- Criado a partir do template oficial `FabricMC/fabric-example-mod` (branch `26.3`).
- **Minecraft Java 26.3** (sem ofuscação, nomes oficiais da Mojang), **Fabric Loader 0.20.1**, **Fabric API 0.166.2+26.3**, Loom 1.19, Gradle 9.8.2, **Java 25**.
- O `JAVA_HOME` do sistema é o JDK 17, por isso `gradle.properties` tem `org.gradle.java.home` apontando para o JDK 25.
- **H0.1 feita em 2026-11-22**: `mod_id=villagemod`, pacote `com.villagemod`, classe principal `VillageMod` (entrypoint `main`). Sem mixins.
- Source sets separados (`splitEnvironmentSourceSets()` no `build.gradle`): `src/main` (comum) e `src/client` (só cliente, com `com.villagemod.client.VillageModClient`, entrypoint `client`).
- Estrutura de pacotes:
  - `registry/`: `ModRegistry` (helpers `id`, `registerBlock`, que registra bloco + item, e `registerItem`), `ModBlocks`, `ModItems`, `ModCreativeTabs`. O `VillageMod` só chama os `initialize()` deles.
  - `content/block|item|entity/`: classes com comportamento próprio (ainda vazio).
  - `core/village|culture|construction|economy/`: lógica pura, **sem nenhum import do Fabric** (ainda vazio, só `package-info.java`).
- Conteúdo: 2 blocos, `villagemod:ruby_block` ("Bloco de Rubi") e `villagemod:ruby_bricks` ("Tijolos de Rubi").
- **H0.2 feita**: git local na branch `main`, um commit por história (`H0.1 folder structure`, ...). O GitHub ainda não foi configurado (não há `gh` instalado; o usuário faz pelo IntelliJ).
- **H0.3 feita: datagen.** Os JSONs (blockstates, modelos, client items, traduções e loot tables) **não são mais escritos à mão**. Eles são gerados em `src/main/generated` (versionado no git, menos `.cache/`) pelas classes em `src/client/java/com/villagemod/client/datagen/` (`ModModelProvider`, `ModLanguageProvider`, `ModBlockLootProvider`; entrypoint `fabric-datagen`). Em `src/main/resources` ficam só texturas, ícone e `fabric.mod.json`.
  - Bloco simples novo = registrar em `ModBlocks`, adicionar na aba (`ModCreativeTabs`), uma linha em cada provider, a textura, e rodar `gradlew runDatagen` (rodar **separado** do `build`, no mesmo comando falhou).
- Aba própria no criativo: `villagemod:main` (`FabricCreativeModeTab.builder()`), com ícone do Ruby Block e tradução `itemGroup.villagemod.main`. Bloco ou item novo precisa entrar no `displayItems` dela.
- ✅ Compila (`gradlew build`) e o `runClient` carrega sem erros.

## Objetivo imediato

- Épico 0 feito. **H1.1 feita**: moedas `copper_coin`, `silver_coin`, `gold_coin` ("Moeda de Cobre/Prata/Ouro"; o usuário preferiu nomes padrão por enquanto), troco 9 <-> 1 gerado pelo `ModRecipeProvider` (ids `<resultado>_from_<ingrediente>`).
- **H1.2 feita**: `village_marker` ("Marco da Vila"), classe `content/block/VillageMarkerBlock` (eventos `setPlacedBy`, `useWithoutItem`, `affectNeighborsAfterRemoval`; no 26.3 blocos não precisam de `codec()`). Nome sorteado por `core/village/VillageNames` e guardado só num `Map<GlobalPos,String>` static em memória, limpo no `ServerLifecycleEvents.SERVER_STOPPED` (registrado em `ModBlocks.initialize`) para não vazar entre mundos; salvar é a H3.1. `ModRegistry.registerBlock` tem versão com fábrica (`VillageMarkerBlock::new`).
- **H2.1 feita**: entidade `settler` ("Morador"): `content/entity/SettlerEntity` (`PathfinderMob`, goals Float/Panic/WaterAvoidingRandomStroll/LookAtPlayer/RandomLookAround, `removeWhenFarAway` = false), registrada em `registry/ModEntities` (`ModRegistry.registerEntity`, atributos via `FabricDefaultAttributeRegistry`). Ovo `settler_spawn_egg` (`Item.Properties().spawnEgg(type)` + `SpawnEggItem::new`, textura própria em `textures/item`). Cliente: `client/render/SettlerRenderer` (`HumanoidMobRenderer` + `HumanoidModel.createMesh`, textura 64x64 em `textures/entity/settler.png`), registrado no `VillageModClient` com `ModelLayerRegistry` e `EntityRendererRegistry`.
- **H2.2 feita**: `core/village/SettlerKind` (MAN, WOMAN, CHILD com escala 0.6; `TEXTURE_VARIANTS = 2`) e `SettlerNames`. No `SettlerEntity`: dados sincronizados `KIND` e `VARIANT` (`SynchedEntityData`), sorteados no `finalizeSpawn`, salvos em `addAdditionalSaveData`/`readAdditionalSaveData` (`ValueOutput`/`ValueInput`); nome = custom name do vanilla (sempre visível); criança menor via atributo `Attributes.SCALE`. Cliente: `SettlerRenderState` + `extractRenderState`; texturas em `textures/entity/settler/<kind>_<n>.png`. Moradores da H2.1 (sem dados) carregam como MAN variante 0 sem nome.
- **H2.3 feita**: `core/village/SettlerDialogue` sorteia a CHAVE da frase (`dialogue.villagemod.<topic>.<n>`; topics work 5, life 5, weather.clear 3, weather.rain 4; com chuva, 50% de chance de comentar a chuva). Texto só nos providers de tradução: ao adicionar frases, atualizar a contagem no enum `Topic`. `SettlerEntity.mobInteract` manda `message.villagemod.settler_says` ("%s: \"%s\"") só no servidor e só na mão principal.
- **H2.4 feita**: item de teste `bed_assigner` ("Marcador de Cama (teste)", `content/item/BedAssignerItem`): agachar + clicar numa cama guarda a cabeceira no componente `ModDataComponents.SELECTED_BED` (BlockPos); clicar num morador chama `SettlerEntity.assignBed` (que faz `setHomeTo(cama, 16)`). Sem agachar, a cama tenta deitar o jogador antes do item agir. `SettlerEntity.mobInteract` devolve PASS com o item na mão para o `interactLivingEntity` do item rodar. Cama salva como "bed" (`storeNullable`/`read` com `BlockPos.CODEC`). Goal próprio `content/entity/SleepInBedGoal` (noite = `level.isDarkOutside()`, usa `startSleeping`/`stopSleeping` do vanilla) + `MoveTowardsRestrictionGoal`. **Épico 2 completo.**
- **H3.1 feita**: `core/village/Village` (id, name, dimension como String, x/y/z, radius 32) e `VillageManager` (found, findByMarker, abandonByMarker, all, nextId), Java puro. Novo pacote `world/`: `VillageSavedData` (`SavedData` com `Codec`/`RecordCodecBuilder`, `SavedDataType` id `villagemod:villages`, guardado em `server.getDataStorage()`; toda mudança chama `setDirty()`). Novo pacote `command/`: `VillageCommand` (`/village list`), registrado por `registry/ModCommands` via `CommandRegistrationCallback`. O `VillageMarkerBlock` usa o `VillageSavedData` (o Map static e o evento SERVER_STOPPED foram removidos).
- **Extra (pedido do usuário): modo debug** `/village debug true|false`. Servidor: `debug/VillageDebug` (Set de UUIDs com debug ligado, `refresh(server)` reenvia a lista; chamar sempre que as vilas mudarem) e `debug/VillageDebugPayload` (pacote S2C registrado com `PayloadTypeRegistry.clientboundPlay()`). Cliente: `client/debug/VillageDebugRenderer` desenha com a API vanilla `Gizmos` (`Gizmos.line`, `billboardTextOverBlock`) no `ClientTickEvents.END_CLIENT_TICK`, dentro de `client.collectPerTickGizmos()` (o `tick()` roda dentro da coleta e antes do `drainGizmos`).
- **H3.2 feita**: `Village` tem `residents` (List<UUID>, salvo como "residents" com `optionalFieldOf` para aceitar saves antigos). Ao fundar, o `VillageMarkerBlock` faz nascer 3 moradores (`ModEntities.SETTLER.spawn(level, s -> s.joinVillage(v), pos, MOB_SUMMONED, false, false)`, y pelo `Heightmap.MOTION_BLOCKING_NO_LEAVES`). `SettlerEntity`: `villageId`/`villageCenter`/`villageRadius` salvos; `updateHome()` decide o `setHomeTo` (vila > cama (16) > nenhum); `die()` remove da vila e avisa no chat; a cada 100 ticks confere se a vila ainda existe (senão `leaveVillage`). `/village list` mostra o número de moradores.
- **Ajuste pedido pelo usuário (moradores saíam do raio)**: o `RandomStrollGoal` vanilla sorteia destinos a até 10 blocos do mob e a restrição de home é fraca (3D, só evita quando dá). Trocado por `content/entity/VillageStrollGoal` (sorteia o destino dentro de 85% do raio da vila, y por heightmap). O stroll vanilla ficou só para quem não tem vila (classe anônima que muda o `canUse`). Novo `GatherAtCenterGoal`: de `DailySchedule.GATHER_START` (11000) até amanhecer, moradores com vila ficam a até 3 blocos do marco (quem tem cama vai dormir quando escurece, pois o SleepInBedGoal tem prioridade maior). Hora do dia = `level.getOverworldClockTime()` (26.x usa "clocks"). Prioridades: Float 0, Panic 1, Sleep 2, Gather 3, MoveTowardsRestriction 4, VillageStroll 5, stroll vanilla 6, LookAtPlayer 7, RandomLookAround 8.
- **Feature pedida: visão isométrica.** Clique direito no Marco da Vila (com vila registrada) -> servidor manda `network/OpenVillageViewPayload` (registrado em `registry/ModNetworking`) -> cliente abre `client/view/IsometricViewScreen`: cria um `Marker` (`EntityTypes.MARKER`, só no cliente, fora do mundo) e faz `client.setCameraEntity(marker)`; yaw 45 / pitch 45 (pedido do usuário); distância = `frameDistance()` * zoom, com frameDistance = (raio * 1.15) / sen(menor meia-abertura entre o FOV vertical e o horizontal; usa `options.fov()` e o formato da janela), então zoom 1.0 = vila inteira + 15% na tela; setas giram 90°, roda do mouse muda o multiplicador (0.3 a 3.0); redimensionar a janela recalcula; esconde o HUD com `client.gui.hud.toggle()`; `removed()` devolve a câmera e o HUD. Fundo vazio (`extractBackground` sem nada), `isPauseScreen` false. Não é projeção ortográfica (exigiria mixin). No 26.3: tipos de entidade vanilla ficam em `EntityTypes`, teclas em `InputConstants` (não há `org.lwjgl.glfw`), GUI usa `GuiGraphicsExtractor` (`centeredText`, `text`). A mensagem de chat com nome/coordenadas do marco foi trocada pela visão.
- **H3.3 feita**: estoque da vila. **Decisão do usuário: os baús NÃO são esvaziados.** O baú da vila é um baú normal; a vila guarda uma CÓPIA do conteúdo de cada baú (`core/village/VillageChest`: `BlockCoord` + `Map<itemId, count>`), atualizada por `world/VillageChestScanner` (END_SERVER_TICK a cada 100 ticks e na hora do `/village info`; só chunks carregados; baú que sumiu sai da lista). `Village`: `chests` (List<VillageChest>), `totalItems()` (soma ordenada), `contains(dim, x, z)` (raio horizontal); `VillageManager.findContaining`. Recursos abstratos ficam como RESUMO calculado: `core/economy/ResourceType` (WOOD, STONE, FOOD), `ResourceStock`, `world/ResourceValues.summarize` (tag logs = 4 madeira, planks = 1, stone_crafting_materials = 1 pedra, comida = nutrition). Ao fundar a vila, o marco coloca um baú no bloco de cima (se couber), já ligado. Item de teste `chest_marker` (agachar + clicar num Container dentro do raio liga/desliga). `/village info [id]` lista cada item (nome traduzido via `ItemStack.getHoverName()`) e o resumo. Campos salvos com `optionalFieldOf`. Próxima: **H3.4 Painel da vila**.
- PowerShell: não use nomes de função curtos como `R`, `C`, `P` (podem ser apelidos de comandos e ganham da função).
- No 26.3, `RecipeProvider.buildRecipes()` é `public` (o Fabric alarga o acesso): sobrescrever como `protected` não compila.

## Visão de longo prazo (só para contexto, NÃO implementar agora)

O usuário quer criar, **do zero**, um mod de civilizações/vilas de NPCs **inspirado** no Millénaire.

- **Não copie nada do Millénaire.** A licença dele é "All Rights Reserved": nada de código, texturas, plantas de prédios ou nomes (ex.: "denier", "Norman"). Use só ideias gerais.
- Ideia de identidade: culturas próprias (ex.: temas brasileiros, como povos indígenas, quilombos, vilas coloniais, ou culturas de fantasia).
- Arquitetura planejada:
  - `Village` salva em `SavedData`
  - NPC = `PathfinderMob` com Brain/Goals
  - prédios em `.nbt` (Structure Block) + JSON com custo e níveis de upgrade
  - construção bloco a bloco a partir de uma fila
  - economia com recursos abstratos, reputação por jogador, telas com packets cliente/servidor
- Decisão importante: **simulação abstrata** das vilas longe do jogador (só contas), materializando blocos e NPCs quando ele chega perto. Isso evita forçar o carregamento de chunks.
- Roteiro: (1) NPC simples + moeda → (2) vila mínima (marco de vila, NPCs com casa e sono) → (3) construção bloco a bloco a partir de `.nbt` (o momento "uau", priorizar) → (4) economia → (5) comércio e reputação (alpha publicável) → (6) geração no mundo + simulação abstrata → (7) mais culturas, missões, diplomacia.
- Ficar no **26.3** até o alpha. Não ficar perseguindo snapshots.

## Convenções

- **Tudo que é nome fica em inglês:** pastas, arquivos, pacotes, classes, métodos, variáveis, ids (`ruby_block`), chaves de tradução, comandos (`/village list`) e mensagens de commit. Ids e nomes de arquivo em minúsculas com `_`.
- Em português ficam só: o texto que o jogador lê (`pt_br.json`), os comentários no código e as respostas ao usuário.
- O nome `villagemod` foi confirmado pelo usuário na H0.1.
- O plano com as histórias, em ordem, está em: https://claude.ai/artifact/CdaHT5SxM18Qti7EbyRw24 (o usuário cola a história que for fazer).
- Toda tradução nova vai em **`pt_br.json` e `en_us.json`**.
- Prefira a Fabric API e código vanilla. Evite mixins até ser realmente necessário. Primeiro mixin (necessário, não há evento de FOV): `client/mixin/CameraMixin` (injeta no RETURN de `Camera.calculateFov`), config `src/client/resources/villagemod.client.mixins.json` (compatibilityLevel JAVA_25), registrado no `fabric.mod.json` com environment client. Métodos de mixin com prefixo `villagemod$`.
- Mantenha a lógica do mod (vilas, NPCs, economia) separada do código específico do loader, para facilitar um port futuro.
- Faça mudanças pequenas e teste com `runClient` depois de cada uma.
- Docs: https://docs.fabricmc.net/ · Wiki: https://wiki.fabricmc.net/ · Discord do Fabric: https://discord.gg/v6v4pMv
