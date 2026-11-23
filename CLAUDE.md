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
- Conteúdo: 2 blocos, `villagemod:ruby_block` ("Bloco de Rubi") e `villagemod:ruby_bricks` ("Tijolos de Rubi"), cada um com blockstate, modelo `cube_all`, client item, textura, traduções e loot table escritos à mão (a H0.3 troca isso por datagen).
- Aba própria no criativo: `villagemod:main` (`FabricCreativeModeTab.builder()`), com ícone do Ruby Block e tradução `itemGroup.villagemod.main`. Bloco ou item novo precisa entrar no `displayItems` dela.
- ✅ Compila (`gradlew build`) e o `runClient` carrega sem erros.

## Objetivo imediato

- Seguir as histórias do plano em ordem. Próxima: **H0.2** (git). Depois H0.3 (datagen).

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
- Prefira a Fabric API e código vanilla. Evite mixins até ser realmente necessário.
- Mantenha a lógica do mod (vilas, NPCs, economia) separada do código específico do loader, para facilitar um port futuro.
- Faça mudanças pequenas e teste com `runClient` depois de cada uma.
- Docs: https://docs.fabricmc.net/ · Wiki: https://wiki.fabricmc.net/ · Discord do Fabric: https://discord.gg/v6v4pMv
