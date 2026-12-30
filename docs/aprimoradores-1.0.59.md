# Aprimoradores Tech e Energia Redstônica

Fornalhas Tech 1.0.63 para Minecraft 1.21.11, NeoForge 21.11.48 e Java 21.

## Níveis

| Material | Economia de combustível | Chance de lingote adicional | Capacidade do gerador | Geração por tick | Slots por grupo |
| --- | ---: | ---: | ---: | ---: | ---: |
| Ferro | 10% | 10% | 25.000 ER | 25 ER | 2 |
| Ouro | 15% | 15% | 50.000 ER | 50 ER | 3 |
| Esmeralda | 20% | 20% | 75.000 ER | 75 ER | 4 |
| Diamante | 25% | 25% | 100.000 ER | 100 ER | 5 |
| Netherita | 50% | 50% | 150.000 ER | 150 ER | 6 |

Equipe um aprimorador de cada vez no slot **Aprimorador**. A eficiência de combustível desconta o custo de cada unidade de trabalho sem interferir no tempo da receita ou no multiplicador do núcleo. Ela se aplica aos três modos de processamento e usa o tempo de queima informado pelo combustível para o modo em questão.

A eficiência mineral faz um sorteio por item consumido em receitas cujas entradas estejam em `c:raw_materials` e cujos resultados estejam em `c:ingots`. Se faltar espaço, o resultado adicional já sorteado fica salvo até haver espaço na saída.

## Receitas de fabricação

Cada combinação de categoria e nível produz um aprimorador. A fabricação ocorre em uma bancada 3×3.

| Categoria | Centro da receita de Ferro |
| --- | --- |
| Eficiência de Combustível | Carvão |
| Eficiência Mineral | Ferro bruto |
| Geração Energética | Bloco de redstone |
| Armazenamento | Baú |

**Ferro** usa quatro pepitas de ferro (`n`) nos cantos, quatro pós de redstone (`R`) nas bordas e o ingrediente da categoria (`C`) no centro.

```text
n R n
R C R
n R n
```

**Ouro, Esmeralda, Diamante e Netherita** usam sete pepitas de ferro (`n`), uma unidade do material do novo nível (`M`) e o aprimorador anterior da mesma categoria (`P`).

```text
n M n
n P n
n n n
```

| Nível fabricado | Material no topo | Aprimorador no centro |
| --- | --- | --- |
| Ouro | Barra de ouro | Ferro |
| Esmeralda | Esmeralda | Ouro |
| Diamante | Diamante | Esmeralda |
| Netherita | Barra de netherita | Diamante |

## Armazenamento de itens

O aprimorador amplia os três grupos, de dois slots de cada tipo no Ferro a seis de cada tipo na Netherita. A fornalha continua processando uma receita por vez, alterna as entradas válidas e deposita o resultado primeiro em pilhas compatíveis. Esvazie os slots que seriam fechados antes de reduzir a capacidade.

Funis acessam as entradas pelo topo, os combustíveis pelas laterais e as saídas pela base. A base também permite retirar baldes dos slots de combustível.

## Geração, armazenamento e transferência

- **1 ER = 1 FE.** A carga interna e as conexões externas usam as capabilities transacionais de energia do NeoForge.
- **Rendimento por item** = 10 × o tempo de queima do combustível em ticks na fundição. A mesma fórmula vale para combustíveis de outros mods.
- **Geração por tick** = capacidade do aprimorador ÷ 1.000. Com combustível suficiente e sem transferências durante a carga, o gerador enche em 1.000 ticks (50 segundos a 20 TPS). O gerador acumula as frações de ER de capacidades personalizadas. A fornalha suspende o processamento para gerar energia.
- **Transferência de até 100 ER/tick** (2.000 ER/s a 20 TPS), compartilhados entre carga interna, envio pelas seis faces e extrações externas. O limite do equipamento receptor também é respeitado.
- **Capacidade configurável** por nível em `fornalhastech-server.toml`, na seção `generatorCapacity`. Se a capacidade baixar, a energia excedente continua disponível para extração e a geração volta quando houver espaço.
- Ao encher o reservatório, a fornalha guarda o potencial restante do combustível já consumido. O inventário, o progresso e as reservas de energia são persistidos ao salvar o mundo e ao alternar de modo.
- A interface mostra o combustível à esquerda, o equipamento recarregável à direita e o total de ER abaixo. Retire o aprimorador para voltar ao processamento convencional.

### Combustíveis vanilla do Minecraft 1.21.11

As famílias abaixo incluem as variantes aceitas como combustível pelo registro do jogo.

| Combustível ou família | Ticks de queima | ER por item |
| --- | ---: | ---: |
| Balde de lava (devolve o balde vazio) | 20.000 | 200.000 |
| Bloco de carvão | 16.000 | 160.000 |
| Bloco de algas secas | 4.001 | 40.010 |
| Vara de blaze | 2.400 | 24.000 |
| Carvão ou carvão vegetal | 1.600 | 16.000 |
| Barcos, jangadas e variantes com baú | 1.200 | 12.000 |
| Placas suspensas de madeira | 800 | 8.000 |
| Troncos, madeiras, blocos de bambu, tábuas, mosaico de bambu, escadas de madeira e de mosaico, alçapões, placas de pressão, prateleiras, cercas e portões | 300 | 3.000 |
| Blocos musicais, estantes, estantes entalhadas, púlpitos, toca-discos, baús e baús com armadilha, bancadas, sensores de luz diurna, estandartes, arcos, bestas, varas de pescar, escadas de mão, teares, barris, bancadas de cartografia, de flechas e de ferraria, composteiras e raízes de mangue | 300 | 3.000 |
| Placas de madeira comuns, portas de madeira e ferramentas de madeira, incluindo lança e espada | 200 | 2.000 |
| Lajes de madeira e de mosaico de bambu | 150 | 1.500 |
| Lãs, botões de madeira, gravetos, mudas, tigelas, arbustos secos, grama seca curta e alta, azaleias e folhas caídas | 100 | 1.000 |
| Tapetes de lã | 67 | 670 |
| Bambus e andaimes | 50 | 500 |

## Animações

Cada detalhe quadrado das vértices acompanha o ciclo geral com três pulsos em losango que se expandem a partir do centro. Cada pulso percorre 25% da extensão e atinge 75% da luminância original em RGB linear. O ciclo leva 40 ticks em funcionamento e 80 ticks em repouso com núcleo. A mudança de velocidade conserva a posição dos pulsos no ciclo.
