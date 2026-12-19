package io.github.professorengineergit.tentako.features.people.markdown

/** most used only on purpose; unknown codes stay as text */
object Emoji {
    private val table: Map<String, String> = mapOf(
        "+1" to "👍", "thumbsup" to "👍", "-1" to "👎", "thumbsdown" to "👎", "tada" to "🎉", "heart" to "❤️",
        "rocket" to "🚀", "eyes" to "👀", "smile" to "😄", "laughing" to "😆", "joy" to "😂", "confused" to "😕",
        "slightly_smiling_face" to "🙂", "wink" to "😉", "grin" to "😁", "sweat_smile" to "😅", "thinking" to "🤔",
        "sob" to "😭", "cry" to "😢", "heart_eyes" to "😍", "sunglasses" to "😎", "upside_down_face" to "🙃",
        "raised_hands" to "🙌", "clap" to "👏", "pray" to "🙏", "wave" to "👋", "muscle" to "💪", "ok_hand" to "👌",
        "point_right" to "👉", "point_left" to "👈", "point_up" to "☝️", "point_down" to "👇", "v" to "✌️",
        "fire" to "🔥", "sparkles" to "✨", "star" to "⭐", "star2" to "🌟", "zap" to "⚡", "boom" to "💥",
        "100" to "💯", "white_check_mark" to "✅", "heavy_check_mark" to "✔️", "x" to "❌", "warning" to "⚠️",
        "no_entry" to "⛔", "no_entry_sign" to "🚫", "construction" to "🚧", "bug" to "🐛", "memo" to "📝",
        "pencil" to "📝", "pencil2" to "✏️", "book" to "📖", "books" to "📚", "bookmark" to "🔖", "label" to "🏷️",
        "lock" to "🔒", "unlock" to "🔓", "key" to "🔑", "bulb" to "💡", "mag" to "🔍", "wrench" to "🔧",
        "hammer" to "🔨", "gear" to "⚙️", "package" to "📦", "truck" to "🚚", "recycle" to "♻️",
        "lipstick" to "💄", "art" to "🎨", "white_flag" to "🏳️", "checkered_flag" to "🏁", "triangular_flag_on_post" to "🚩",
        "arrow_up" to "⬆️", "arrow_down" to "⬇️", "arrow_right" to "➡️", "arrow_left" to "⬅️", "arrow_forward" to "▶️",
        "chart_with_upwards_trend" to "📈", "chart_with_downwards_trend" to "📉", "bar_chart" to "📊",
        "calendar" to "📆", "date" to "📅", "clock" to "🕐", "hourglass" to "⌛", "stopwatch" to "⏱️",
        "computer" to "💻", "iphone" to "📱", "keyboard" to "⌨️", "globe_with_meridians" to "🌐", "link" to "🔗",
        "email" to "📧", "envelope" to "✉️", "mailbox" to "📫", "bell" to "🔔", "no_bell" to "🔕", "speech_balloon" to "💬",
        "thought_balloon" to "💭", "question" to "❓", "grey_question" to "❔", "exclamation" to "❗",
        "heavy_plus_sign" to "➕", "heavy_minus_sign" to "➖", "information_source" to "ℹ️", "loudspeaker" to "📢",
        "mega" to "📣", "pushpin" to "📌", "paperclip" to "📎", "scroll" to "📜", "clipboard" to "📋",
        "file_folder" to "📁", "open_file_folder" to "📂", "inbox_tray" to "📥", "outbox_tray" to "📤",
        "trophy" to "🏆", "medal_sports" to "🏅", "gift" to "🎁", "balloon" to "🎈", "confetti_ball" to "🎊",
        "coffee" to "☕", "pizza" to "🍕", "beer" to "🍺", "cake" to "🍰", "apple" to "🍎", "seedling" to "🌱",
        "evergreen_tree" to "🌲", "sunny" to "☀️", "cloud" to "☁️", "rainbow" to "🌈", "snowflake" to "❄️",
        "earth_africa" to "🌍", "earth_americas" to "🌎", "earth_asia" to "🌏", "octocat" to "🐙", "octopus" to "🐙",
        "cat" to "🐱", "dog" to "🐶", "penguin" to "🐧", "snake" to "🐍", "crab" to "🦀", "whale" to "🐳",
        "unicorn" to "🦄", "robot" to "🤖", "ghost" to "👻", "skull" to "💀", "alien" to "👽", "poop" to "💩",
        "see_no_evil" to "🙈", "raising_hand" to "🙋", "man_shrugging" to "🤷‍♂️", "woman_shrugging" to "🤷‍♀️",
        "shrug" to "🤷", "facepalm" to "🤦", "rotating_light" to "🚨", "green_heart" to "💚", "blue_heart" to "💙",
        "purple_heart" to "💜", "yellow_heart" to "💛", "broken_heart" to "💔", "heavy_heart_exclamation" to "❣️",
        "white_circle" to "⚪", "red_circle" to "🔴", "large_blue_circle" to "🔵", "green_circle" to "🟢",
        "yellow_circle" to "🟡", "black_circle" to "⚫", "arrows_counterclockwise" to "🔄", "repeat" to "🔁",
        "twisted_rightwards_arrows" to "🔀", "rewind" to "⏪", "fast_forward" to "⏩", "test_tube" to "🧪",
        "alembic" to "⚗️", "microscope" to "🔬", "telescope" to "🔭", "dart" to "🎯", "jigsaw" to "🧩",
        "building_construction" to "🏗️", "card_file_box" to "🗃️", "wastebasket" to "🗑️", "fork_and_knife" to "🍴",
        "lady_beetle" to "🐞", "ambulance" to "🚑", "adhesive_bandage" to "🩹", "pill" to "💊", "money_with_wings" to "💸",
        "dollar" to "💵", "moneybag" to "💰", "chart" to "💹", "wheelchair" to "♿", "speech" to "💬", "zzz" to "💤",
        "house" to "🏠", "office" to "🏢", "school" to "🏫", "airplane" to "✈️", "car" to "🚗", "ship" to "🚢",
        "milky_way" to "🌌", "crystal_ball" to "🔮", "game_die" to "🎲", "video_game" to "🎮", "musical_note" to "🎵",
        "headphones" to "🎧", "camera" to "📷", "movie_camera" to "🎥", "tv" to "📺", "radio" to "📻",
        "battery" to "🔋", "electric_plug" to "🔌", "flashlight" to "🔦", "candle" to "🕯️", "shield" to "🛡️",
        "passport_control" to "🛂", "busts_in_silhouette" to "👥", "bust_in_silhouette" to "👤",
        "handshake" to "🤝", "writing_hand" to "✍️", "nail_care" to "💅", "selfie" to "🤳", "brain" to "🧠",
        "hugs" to "🤗", "partying_face" to "🥳", "star_struck" to "🤩", "exploding_head" to "🤯", "nerd_face" to "🤓",
        "monocle_face" to "🧐", "zipper_mouth_face" to "🤐", "relieved" to "😌", "neutral_face" to "😐",
        "expressionless" to "😑", "unamused" to "😒", "rage" to "😡", "angry" to "😠", "scream" to "😱",
        "flushed" to "😳", "sleeping" to "😴", "mask" to "😷", "innocent" to "😇", "smirk" to "😏", "yum" to "😋",
        "blush" to "😊", "relaxed" to "☺️", "kissing_heart" to "😘", "stuck_out_tongue" to "😛", "hushed" to "😯",
        "pensive" to "😔", "disappointed" to "😞", "worried" to "😟", "grimacing" to "😬", "rofl" to "🤣",
        "heavy_exclamation_mark" to "❗", "copyright" to "©️", "registered" to "®️", "tm" to "™️",
        "arrow_upper_right" to "↗️", "new" to "🆕", "free" to "🆓", "up" to "🆙", "cool" to "🆒", "ok" to "🆗",
        "sos" to "🆘", "soon" to "🔜", "top" to "🔝", "back" to "🔙", "end" to "🔚", "on" to "🔛",
        "one" to "1️⃣", "two" to "2️⃣", "three" to "3️⃣", "four" to "4️⃣", "five" to "5️⃣", "hash" to "#️⃣",
    )

    private val code = Regex(":([a-z0-9_+-]{1,40}):")

    fun of(name: String): String? = table[name.lowercase()]

    /** leaves unknown ones and times like 10:30:00 alone */
    fun replace(text: String): String {
        if (text.indexOf(':') < 0) return text
        return code.replace(text) { m -> table[m.groupValues[1]] ?: m.value }
    }
}
