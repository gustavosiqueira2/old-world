---
name: blueprints
description: Como criar, copiar, nomear, agrupar ou renomear plantas de prédios (.nbt do Structure Block + JSON em data/oldworld/blueprint). Use ao adicionar ou mexer em qualquer planta.
---

# Plantas (prédios) do Old World

- O usuário desenha as plantas com Structure Block no mundo `run/saves/village_buildings_bps`. Elas são salvas em `generated/minecraft/structure(s)` e copiadas para `data/oldworld/structure/<cultura>/` (casas em `<cultura>/house/`, ex.: `egypt/house/e_house_1.nbt`; o campo `structure` do JSON fica `oldworld:egypt/house/e_house_1`). O JSON fica em `data/oldworld/blueprint/`.
- Nome = `(cultura)_(função)_(nome)`. A função vem de `BuildingCategory.namePrefix`: `house`, `fac`, `strut`, `storage`, `center` (o centro nasce com a vila pelo `StarterVillage`, fora do menu).
- O `y_offset` é decisão do usuário: não deduza pelo Marcador de Frente.
- Variações do mesmo prédio (as 6 casas): cada uma é uma planta com `"group": "oldworld:e_house"` no JSON. O menu mostra um botão só (o grupo) e cada lote sorteia uma (`BlueprintLibrary.pickVariants`), sem repetir a casa dos 2 lotes anteriores nem das 2 últimas da vila (`NO_REPEAT`).
- Renomear ou apagar uma planta exige uma linha em `BlueprintRenames` (migra os saves).
- `"reach": 40` = alcance pelas ruas em blocos (`Blueprint.reach`; ao clicar, a linha verde -> vermelho do `RoadReach`). Sem o campo, 0.
- `"happiness": 1` = felicidade que o prédio pronto dá por CASA PRONTA no alcance (`VillageBuffs`; o bar). Buff não repete: dois bares na mesma casa = +1. Precisa de `reach`. Campo novo de planta vai no 2º grupo do `BlueprintLoader` (`ExtraJson`): o 1º já tem 16.
- No 26.x a paleta do .nbt usa as chaves `id`/`properties` (minúsculas). Com `Name`/`Properties`, o jogo lê tudo como ar, sem erro.
