# Old World

Mod para **Minecraft Java 26.3** (Fabric) com vilas que crescem sozinhas. A vila tem necessidades (comida, casas, trabalho), planeja o que construir, junta material e levanta os prédios bloco a bloco. O jogador acompanha tudo por uma visão de cima e também pode mandar construir.

> Em desenvolvimento, ainda antes do alpha. Saves de versões antigas podem quebrar.

## O que já funciona

- **Marco da Vila:** colocar o bloco funda uma vila, com um nome sorteado.
- **Visão da vila** (tecla `V`): mostra a vila vista de cima, com painéis de resumo, inventário, tarefas e informações de cada construção.
- **Construção:** a vila escolhe sozinha o que construir conforme o que falta. O jogador também pode escolher uma planta (Casas, Trabalho, Centro), clicar para colocar uma ou arrastar para encher uma área. Também dá para traçar ruas retas.
- **Material de construção:** cada obra custa material, que a vila tira da Mina de Material.
- **Trabalho e produção:** locais de trabalho têm vagas, e a primeira cadeia de comida já funciona: o campo de trigo abastece a padaria, que faz pão.
- **Crescimento:** a força de trabalho (*workforce*) da vila só aumenta quando a comida está garantida.
- **Moedas** de cobre, prata e ouro, com troco 9 ↔ 1 na bancada.
- **Configurações do mod** (tecla `K`).

## Requisitos

- Minecraft Java **26.3**
- [Fabric Loader](https://fabricmc.net/) **0.20.1** ou mais novo
- [Fabric API](https://modrinth.com/mod/fabric-api)
- Java **25**

## Como compilar e rodar

```bash
./gradlew build          # gera o .jar em build/libs/
./gradlew runClient      # abre o jogo com o mod
./gradlew runDatagen     # gera os JSONs (rode separado do build)
```

No Windows, use `gradlew.bat` ou `.\gradlew`. O Gradle precisa do JDK 25. Se o `JAVA_HOME` apontar para outra versão, ajuste `org.gradle.java.home` no `gradle.properties`.

## Comandos úteis (testes)

| Comando | O que faz |
|---|---|
| `/village list` · `/village info` | Lista as vilas e mostra os dados da vila onde você está |
| `/village give material <n>` | Dá material de construção à vila onde você está |
| `/village autobuild true\|false` | Liga ou desliga a construção automática da vila |
| `/village plan` | A vila escolhe a próxima obra agora |
| `/village construct <planta> [pos]` | Cria uma obra com a planta escolhida |
| `/village upgrade [pos]` | Melhora o prédio onde você está |
| `/village instantbuild true\|false` | Faz as obras ficarem prontas na hora (todas as vilas) |

## Estrutura do código

```
src/
  main/      código comum (servidor e cliente)
    java/com/oldworld/
      core/      lógica pura das vilas, sem nada do Fabric
      world/     liga a lógica ao mundo do Minecraft
      registry/  blocos, itens, abas do criativo
      content/   blocos e itens com comportamento próprio
      network/   pacotes entre cliente e servidor
      command/   comandos /village e /blueprint
    generated/   JSONs gerados pelo datagen (não editar à mão)
    resources/   texturas, plantas (.nbt) e fabric.mod.json
  client/    código só do cliente (telas, renderização, datagen)
  gametest/  testes automáticos (client gametests)
```

O pacote `core/` não usa nada do Fabric, para facilitar levar o mod para outro loader no futuro.

## Plantas dos prédios

As plantas são desenhadas no jogo com o Structure Block e ficam em `src/main/resources/data/oldworld/structure/` (`.nbt`), cada uma com um JSON em `data/oldworld/blueprint/`. O nome segue o padrão `(cultura)_(função)_(nome)`, por exemplo `e_house_simple_1`.

## Testes

```bash
./gradlew runClientGameTest -Ptests=Builder   # roda só um teste (prefixo da classe)
./gradlew runClientGameTest                   # roda todos
```

As capturas de tela dos testes ficam em `build/run/clientGameTest/screenshots/`.

## Documentação

- `docs/history.md`: histórico de cada história, com as decisões tomadas e o motivo
- `docs/epic_N.md`: planos de cada épico
- `CLAUDE.md`: regras do projeto

## Roteiro

Moeda e NPC → vila mínima → construção bloco a bloco → economia → comércio e reputação (**alpha**) → vilas geradas no mundo, com simulação enquanto o jogador está longe → mais culturas, missões e diplomacia.

## Licença

Todos os direitos reservados.
