package com.invisia.financeiro.app.ui

/**
 * Os desenhos dos ícones, em traço de 2 numa grade de 24. Cada aparelho monta os seus a partir daqui (LedgerIcons), para os dois ficarem iguais.
 * Em cada um: o traço; depois de "|", o que é traço grosso; depois de outro "|", o que é cheio.
 */
internal object Glyphs {
    const val MENU = "M4 8h16M4 16h16"
    const val HOME = "M4 11l8-7 8 7v8.5H4z"
    const val WALLET = "M4 7.5h16v12H4zM4 7.5l11-3.5v3.5M15.5 13.5h1"
    const val REPEAT = "M5 11a7 7 0 0 1 12-4l2 2M19 13a7 7 0 0 1-12 4l-2-2M19 5v4h-4M5 19v-4h4"
    const val BARS = "M5 20v-7M12 20V4M19 20V9"
    const val GEAR = "M6 12a6 6 0 1 0 12 0a6 6 0 1 0-12 0M10.2 12a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0-3.6 0|M12 3.4v1.4M12 19.2v1.4M3.4 12h1.4M19.2 12h1.4M5.9 5.9l1 1M17.1 17.1l1 1M18.1 5.9l-1 1M6.9 17.1l-1 1"
    const val EYE = "M2.25 12.4Q12 2.6 21.75 12.4Q12 22.1 2.25 12.4Z||M9.1 12.2a2.9 2.9 0 1 0 5.8 0a2.9 2.9 0 1 0-5.8 0Z"
    const val EYE_SHUT = "M2.25 9.75Q12 19.5 21.75 9.75M12 14.85v3.75M6.15 13.2l-2 3M17.85 13.2l2 3"
    const val CARD = "M5.5 5.5h13a2.5 2.5 0 0 1 2.5 2.5v8a2.5 2.5 0 0 1-2.5 2.5h-13a2.5 2.5 0 0 1-2.5-2.5v-8a2.5 2.5 0 0 1 2.5-2.5zM3 10h18"
    const val GAUGE = "M4 17a8 8 0 1 1 16 0M12 17l4-5"
    const val ARROW = "M4 12h14M13 6.5l5.5 5.5L13 17.5"
    const val TAG = "M4 4h8l8 8-8 8-8-8zM8.3 8.3h.01"
    const val LOCK = "M7.5 10.5h9a2.5 2.5 0 0 1 2.5 2.5v5a2.5 2.5 0 0 1-2.5 2.5h-9a2.5 2.5 0 0 1-2.5-2.5v-5a2.5 2.5 0 0 1 2.5-2.5zM8 10.5V8a4 4 0 0 1 8 0v2.5"
    const val BELL = "M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 1.5h-15zM10.3 21h3.4"
    const val CLOCK = "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0M12 7v5l3.5 2"
    const val SAVE = "M12 4v11M7.5 11l4.5 4.5 4.5-4.5M4.5 20h15"
    const val BRING = "M12 15.5v-11M7.5 9L12 4.5l4.5 4.5M4.5 20h15"
    const val TABLE = "M6 4.5h12a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2h-12a2 2 0 0 1-2-2v-11a2 2 0 0 1 2-2zM4 9.5h16M4 14.5h16M10 9.5v10"
    const val BOX = "M4 4.5h16v4.5H4zM5.5 9v10.5h13V9M10 13h4"
    const val TRASH = "M4.5 7h15M9.5 7V4h5v3M6.5 7l1 13h9l1-13"
    const val PERSON = "M8.3 8.5a3.7 3.7 0 1 0 7.4 0a3.7 3.7 0 1 0-7.4 0M4.5 20a7.5 7.5 0 0 1 15 0"
    const val SHIELD = "M12 3.5l7 2.6v5.4c0 4.3-2.9 7.6-7 9-4.1-1.4-7-4.7-7-9V6.1zM9 12l2.2 2.2 4-4.2"
    const val BANK = "M3.5 9.5L12 4l8.5 5.5zM5.5 9.5V17M10 9.5V17M14 9.5V17M18.5 9.5V17M3.5 20h17"
    const val COIN = "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0M14.5 9.6Q13.8 8.3 12 8.3Q9.6 8.3 9.6 10.1Q9.6 11.6 12 12Q14.5 12.4 14.5 14Q14.5 15.7 12 15.7Q10 15.7 9.4 14.3M12 6.5v1.8M12 15.7v1.8"
    const val CONTRAST = "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0||M12 3.5a8.5 8.5 0 0 1 0 17z"
    const val HELP = "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0M9.6 9.7a2.5 2.5 0 1 1 3.7 2.2c-.8.5-1.3 1-1.3 1.9M12 16.7h.01"
    const val INFO = "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0M12 11v5.5M12 7.7h.01"
    const val FILE = "M6 3.5h8l4 4v13H6zM14 3.5v4h4M9 13h6M9 16.5h6"
    const val CODE = "M8.5 8l-4 4 4 4M15.5 8l4 4-4 4M13.5 5.5l-3 13"
    const val DOWN = "M6.5 9.5l5.5 5.5 5.5-5.5"
    const val CHEVRON = "M9.5 6.5l5.5 5.5-5.5 5.5"
    const val FINGER = "M7 11a5 5 0 0 1 10 0v2.5M9.5 20.5c-1-2-1.5-4.5-1.5-7.5v-2M12 11v4c0 2 .5 4 1.5 5.5M15 16c0 1.5.3 3 1 4M4.5 14.5V11a7.5 7.5 0 0 1 3-6M10.5 3.7A7.5 7.5 0 0 1 19.5 11v4"
}
