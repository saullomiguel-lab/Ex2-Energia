package com.energiaex2.app.ui

/** Textos explicativos dos botões ⓘ. */
val Tips: Map<String, Pair<String, String>> = mapOf(
    "energy" to ("Energia" to "Quantos kWh entraram na bateria. É calculada pela potência ao longo do tempo."),
    "socRange" to ("Bateria de/para" to "A % da bateria no começo e no fim. A barra mostra esse trecho na escala de 0 a 100%."),
    "wallPower" to ("Potência da tomada" to "Quanto o carro está puxando do carregador ou da tomada agora."),
    "battCurrent" to ("Corrente" to "Quantos ampères o carregador está entregando agora."),
    "socRate" to ("Velocidade da carga" to "Quantos % de bateria a recarga ganha por hora. É o jeito mais fácil de comparar carregadores."),
    "cost" to ("Custo" to "Energia × preço por kWh do eletroposto + taxa de ativação, se ele tiver. Sem eletroposto, vale o preço padrão. Se você digitar o valor pago, ele vale no lugar do cálculo."),
    "calcWhy" to ("Por que o painel erra" to "No modo Padrão o painel conta cerca de 4,1 km para cada 1% de bateria (410 km com 100%), um consumo de laboratório perto de 9,6 kWh/100 km. Na estrada, a 110 km/h com ar ligado, o EX2 gasta perto de 15 kWh/100 km. Então cada km rodado tira cerca de 1,5 km do painel."),
    "consSrc" to ("Consumo usado" to "Modelo: fórmula calibrada com testes publicados do EX2 no Brasil. Meu histórico: o modelo corrigido pelo que o app mediu nas suas viagens. Carro agora: o consumo real dos últimos 10 km. Digitar: você informa, por exemplo 14,9."),
    "ambTemp" to ("Temperatura lá fora" to "Vem do sensor do carro. Você pode mexer no controle para simular outra temperatura."),
    "reserve" to ("Reserva" to "Quanto de bateria você quer ter ao chegar. 10% dá folga para fila no eletroposto, desvio ou um carregador quebrado."),
    "panelConv" to ("Conversor do painel" to "Transforma os km que o painel mostra em % de bateria e depois em km reais, com o consumo do cenário escolhido."),
    "stations" to ("Eletropostos" to "Cadastre cada lugar onde você carrega, com o preço por kWh e a taxa de ativação, se tiver. Depois é só escolher o eletroposto em cada recarga do histórico e o custo sai sozinho."),
    "effPeriod" to ("Eficiência do período" to "Energia gasta por km. Se o carro ficou muito tempo ligado parado (ar, som), esse número sobe bastante."),
    "timeline" to ("Linha do tempo" to "Cada linha é um dia, da meia-noite à meia-noite. Azul: viagem. Verde: recarga."),
    "rangeDrop" to ("Queda de autonomia" to "Compara quanto a autonomia do painel caiu com o que você rodou de fato."),
    "v2l" to ("Proteção de carga" to "O fornecimento para quando a bateria chegar nesta %, para sobrar autonomia para você voltar."),
    "chargeLimit" to ("Limite de carga" to "Quando o limite é menor que 100%, o app acompanha a recarga e envia o comando de parada ao carro (AC e DC) assim que a bateria atingir a % escolhida. Com a carga completa periódica ligada, uma recarga vai até 100% após o intervalo escolhido para equilibrar as células LFP."),
    "superSaving" to ("Modo Supereconômico" to "Ativa o modo de máxima economia do carro: modo ECO, ar-condicionado desligado e velocidade limitada a 90 km/h."),
    "live" to ("Ao vivo" to "Mostra os últimos 30 segundos e atualiza a cada segundo. Nada disso é gravado; o que fica no histórico é o resumo da sessão."),
    "partial" to ("Parcial" to "Conta desde a última vez que você tocou em Zerar dados. Serve para medir um trecho, como uma viagem longa."),
    "euse" to ("Uso de energia" to "Separa quanto a bateria gastou dirigindo, quanto gastou parado (ar-condicionado e sistemas) e quanto recuperou nas frenagens regenerativas."),
    "chargeSlices" to ("Fatia de carga" to "Cada recarga entra na bateria como uma fatia com cor e preço próprios. Conforme você dirige, a fatia mais antiga acaba primeiro e o custo do km muda automaticamente para a próxima tarifa. O valor em reais mostra quanto custa a energia que está na bateria agora."),
)
