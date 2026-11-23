# Épico 5: Necessidades, trabalho e produção

Cópia do plano (https://claude.ai/artifact/CdaHT5SxM18Qti7EbyRw24). Se os dois forem diferentes, vale o plano.

A vila passa a **precisar** de coisas. Cada necessidade faz a vila construir um **local de trabalho com vagas**, e quem ocupa a vaga **produz por tempo**, não bloco a bloco. Tudo usa o quadro de tarefas que já existe (`core/work/`): um local de trabalho é só mais uma tarefa, com prioridade de 1 a 9 e N vagas.

```
Necessidade (comida baixa) → a vila planeja a obra (BuildingPlanner) → prédio pronto vira tarefa WORK com N vagas
        ↑                                                                                   ↓
Baú da vila (consumo diário) ← produção por tempo (a cada X horas, Y itens) ← distribuidor escolhe (prioridade 1 a 9)
```

## Regras do sistema

- **Profissão = a vaga que o morador ocupa agora.** Não há classe fixa: como no Timberborn, qualquer adulto pode ocupar qualquer vaga, e a prioridade decide quem vai para onde, como no Oxygen Not Included.
- **Vaga nunca fica vazia por muito tempo.** Se o trabalhador morre, dorme ou é puxado para uma tarefa mais urgente, o distribuidor (`WorkScheduler`) põe outro na próxima rodada, em até 1 segundo. Ele já prefere manter quem estava na tarefa.
- **Produção por tempo.** Cada receita diz: "a cada X horas, gasta A e produz B". O relógio só anda com alguém no posto. 1 hora do jogo = 1.000 ticks (50 segundos reais), e o dia de trabalho vai do amanhecer até a reunião (11 horas).
- **Itens de verdade no baú.** O que é produzido vai direto para o baú da vila (sem ninguém carregar, por enquanto), e o que é gasto sai de lá. Assim, construção, produção e comida usam o mesmo estoque.
- **Tudo é conta, nada é bloco.** Isso deixa pronto o épico 7: uma vila longe do jogador produz só calculando o tempo que passou.

## Números para começar

Com estes valores, 1 fazendeiro e 1 padeiro alimentam 4 moradores. São só um ponto de partida para ajustar testando.

| Local | Vagas | Receita | Tempo por ciclo | Por dia (1 trabalhador) |
| --- | --- | --- | --- | --- |
| Campo de trigo | 2 | nada → 3 trigo | 2 h | 15 trigo |
| Padaria | 1 | 3 trigo → 1 pão | 1 h | até 11 pães |
| Consumo | — | cada morador come 1 pão | 1 vez por dia | 4 moradores = 4 pães |

## H5.1 Necessidades da vila

**História:** Como jogador, quero que a vila precise de coisas para viver, para ela ter motivo para trabalhar e crescer.

**Pronto quando:**

- [ ] Existe a necessidade **Comida**: na hora da reunião, cada morador come 1 comida tirada do baú da vila.
- [ ] A vila calcula para quantos dias tem comida ("comida para 3 dias").
- [ ] Cada necessidade tem um estado: **ok** (3 dias ou mais), **baixa** (1 a 2 dias) ou **faltando** (nada).
- [ ] Quem não comeu fica **com fome**, e isso aparece no painel Moradores.
- [ ] Um painel **Necessidades** na visão isométrica mostra cada necessidade e seu estado.
- [ ] As necessidades ficam em `core/` (Java puro), num formato fácil de aumentar depois (água, fé, lazer).

**Você aprende:** consumo diário, eventos por horário, estados calculados.

## H5.2 Locais de trabalho com vagas

**História:** Como jogador, quero que prédios de trabalho tenham vagas, para os moradores ocuparem e serem substituídos quando faltarem.

**Pronto quando:**

- [ ] O JSON da planta ganha `"workplace": {"workers": 2, "production": "villagemod:bread"}`, e um bloco da planta (barril, mesa) marca o posto de trabalho.
- [ ] Cada prédio pronto com `workplace` vira uma tarefa `WORK` no quadro, com vagas = `workers` e prioridade 5, ajustável no painel Tarefas.
- [ ] O morador escolhido anda até o posto e fica lá trabalhando, com o item do ofício na mão.
- [ ] Se ele morre, dorme ou vai para uma tarefa mais urgente, outro morador assume a vaga em até 1 segundo.
- [ ] O painel Moradores mostra a profissão atual ("Padeiro na Padaria").

**Você aprende:** um tipo novo de tarefa no quadro, goal de trabalho, profissão como dado calculado.

**Inspiração:** Timberborn (locais com vagas) e Oxygen Not Included (prioridades).

## H5.3 Produção por tempo

**História:** Como jogador, quero que um local produza itens com o tempo, para a vila ter uma economia previsível.

**Pronto quando:**

- [ ] Uma receita de produção fica em `data/villagemod/production/<nome>.json`, com entradas, saídas e horas, e recarrega com `/reload`.
- [ ] O progresso só anda com trabalhador no posto; com 2 trabalhadores, anda 2 vezes mais rápido.
- [ ] Ao completar um ciclo, gasta as entradas e põe as saídas no baú da vila.
- [ ] Sem entrada ou com o baú cheio, o local pausa e o painel mostra o motivo.
- [ ] O progresso fica salvo: fechar e abrir o mundo não perde o ciclo em andamento.

**Você aprende:** tempo do jogo como relógio, receitas em JSON, salvar progresso.

A pasta é `production/`, e não `recipe/`, porque `recipe/` é onde ficam as receitas da mesa de trabalho.

## H5.4 A primeira cadeia de comida

**História:** Como jogador, quero ver trigo virar pão e pão virar comida, para a vila se sustentar sozinha.

**Pronto quando:**

- [ ] Existe a planta **Campo de trigo** (2 vagas), que produz trigo sem entrada.
- [ ] Existe a planta **Padaria** (1 vaga), que transforma trigo em pão.
- [ ] Um teste automático com `/tick sprint` mostra 4 moradores, 1 fazendeiro e 1 padeiro com a comida em "ok" por 5 dias seguidos.
- [ ] Nomes em `pt_br` e `en_us`.

**Inspiração:** a tela 3 do quadro do Egito (pão e cerveja). A cerveja pode ser a segunda receita da padaria depois.

## H5.5 A vila constrói o que precisa

**História:** Como jogador, quero que a vila perceba o que falta e construa o local certo, para ela se virar sem eu mandar.

**Pronto quando:**

- [ ] A planta ganha `"provides": "food"`: qual necessidade ela atende.
- [ ] O `BuildingPlanner` ganha uma regra nova, **depois das camas e antes das melhorias**: necessidade baixa ou faltando → construir um local que atenda a ela.
- [ ] Se esse local precisa de uma entrada que ninguém produz (padaria sem trigo), a vila constrói primeiro quem produz a entrada (o campo).
- [ ] Se todas as vagas estão cheias e a necessidade continua faltando, a vila constrói um segundo local igual.
- [ ] O painel mostra por que a obra foi escolhida ("Comida faltando").

**Você aprende:** planejar por necessidade, dependências entre receitas.

## H5.6 Prioridades por morador (grade estilo Oxygen Not Included)

**História:** Como jogador, quero escolher o que cada morador prefere fazer, para controlar a vila sem mandar em cada um.

**Pronto quando:**

- [ ] Um painel mostra uma grade: moradores nas linhas, tipos de trabalho (construir, plantar, assar...) nas colunas.
- [ ] Cada célula tem um nível: desligado, baixo, normal ou alto. Desligado impede o morador de pegar aquele trabalho (o gancho `canDo` que já existe).
- [ ] O distribuidor olha primeiro a prioridade da tarefa e depois a prioridade pessoal para escolher quem vai.
- [ ] A grade fica salva no morador.

**Inspiração:** a tela de prioridades do Oxygen Not Included.

Vale fazer quando a vila tiver 3 ou mais tipos de trabalho.

## H5.7 Fome e crescimento

**História:** Como jogador, quero que comer bem ou mal mude a vila, para as necessidades terem peso.

**Pronto quando:**

- [ ] Morador com fome trabalha mais devagar (produção pela metade).
- [ ] Depois de 3 dias seguidos sem comer, ele abandona a vila e o chat avisa.
- [ ] Com comida em "ok" e uma cama livre por 1 dia inteiro, chega um morador novo.

**Você aprende:** consequências e o laço de crescimento da vila.

**Ordem sugerida:** H5.1 → H5.2 → H5.3 → H5.4 → H5.5 → H5.7. A H5.6 entra quando houver 3 ou mais tipos de trabalho.
