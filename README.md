# Fornalhas Tech

Esta branch fornece o Fornalhas Tech **1.0.69** para **Minecraft Java 1.21.11**, **NeoForge 21.11.48** e **Java 21**. O Mod ID é `fornalhastech`.

A migração parte do código da versão 1.0.41 publicada para Minecraft 1.19.2, no commit `dc7c9045ac413cf7016282c80c0ecd55bac5fedb`. A linha Forge 43.5.0 permanece em `main`.

## Jogar

Instale o NeoForge 21.11.48 para o Minecraft Java 1.21.11 e coloque o JAR em `mods/` tanto no cliente quanto no servidor dedicado. Use Java 21.

- A Fornalha Tech começa com um slot para cada grupo de processamento: entrada, combustível e saída. Núcleo, especialização e aprimorador aceitam um item por slot. O modo gerador oferece um slot de carga.
- Há sete Núcleos Tech, dois módulos e 24 aprimoradores. Os módulos selecionam fundição em alto-forno ou defumação. Os aprimoradores oferecem economia de combustível, chance de lingote adicional, expansão de armazenamento ou geração de Energia Redstônica compatível com Forge Energy. [Receitas, níveis e valores energéticos](docs/aprimoradores-1.0.59.md).
- Os multiplicadores de velocidade são 2×, 2,5×, 3×, 5×, 7×, 9× e 11×, respectivamente para Base, Cobre, Ferro, Ouro, Esmeralda, Diamante e Netherita. Sem núcleo, o multiplicador é 1. O combustível fornece unidades de trabalho consumidas proporcionalmente ao progresso. O JAR 1.0.41 já seguia esse sistema. A menção a um reservatório de Forge Energy no README antigo descrevia uma implementação anterior.
- Os aprimoradores de armazenamento ampliam a entrada e a saída para 2 a 7 slots e o combustível para 1 a 3 slots. Esvazie os slots que seriam fechados antes de retirar o aprimorador ou trocar por um nível menor.
- Use o botão **P** para escolher uma cor desbloqueada pelo núcleo. Persistem o inventário, o progresso, o combustível, a experiência acumulada e a cor selecionada. Os comparadores, o sinal de processamento e a automação de itens mantêm seu papel.
- A troca de núcleo conserva uma cor escolhida se ela continuar desbloqueada e usa a cor do novo núcleo quando a seleção é automática ou deixa de ser permitida.
- Shift + clique prioriza a entrada quando há uma receita do modo ativo. Se o item também for combustível, o restante pode preencher o slot de combustível. O excedente fica no inventário do jogador.
- Os canais e os quadrados dos cantos brilham em repouso e em funcionamento. Durante a queima, os detalhes usam uma paleta RGB própria. O ciclo dura 40 ticks durante a queima e 80 ticks em repouso com núcleo. Os três pulsos dos canais ocupam 25% do percurso cada e atingem 75% da luminância em RGB linear. Losangos se expandem na frente e convergem atrás, diagonais espelhadas avançam de trás para frente nas laterais e anéis circulares se expandem no topo. Cada quadrado dos cantos recebe três pulsos em losango sincronizados com o ciclo. A fornalha ilumina os blocos ao redor apenas enquanto queima combustível.
- Os módulos de Alto-Forno e Defumador têm frentes próprias e compartilham toda a geometria da fornalha convencional.
- Os Núcleos Tech usam um modelo esférico pixelado nas duas mãos, em primeira e terceira pessoa. As interfaces e os itens descartados usam os sprites originais.

Faça uma cópia do mundo 1.19.2 antes de abri-lo na versão nova. O carregamento converte os formatos antigos de pilhas da Fornalha Tech. A atualização de outros mods e do restante do mundo depende das respectivas ferramentas de migração.

## Compilar e testar

```sh
./gradlew --no-daemon clean build
python3 tools/validate_neoforge_port.py
```

O JAR fica em `build/libs/fornalhas-tech-1.0.69.jar`. O build usa o Gradle Wrapper 9.2.1 com checksum fixo. O GitHub Actions roda o build e as verificações de recursos com Java 21.

`./gradlew test` carrega as receitas com o ambiente de testes do NeoForge e verifica as 34 receitas, a migração de pilhas legadas, os níveis de aprimoramento, as tags de minério bruto e lingote, a persistência e as transações da automação. O validador de recursos verifica as dimensões e o relevo dos cubos, as máscaras, os quadros, os modelos dos itens e a preservação das texturas.

Os alvos `runClient` e `runServer` iniciam, respectivamente, o cliente de desenvolvimento e um servidor dedicado de desenvolvimento. Seus mundos e configurações locais ficam em `run/client` e `run/server`.
