pub const DESK: [u32; 3] = [0x363049, 0xffecd4, 0xf9aa77];
pub const READER_COAT: [u32; 3] = [0xffd600, 0xffb400, 0xfff9df];
pub const ROSE_COAT: [u32; 3] = [0x252731, 0x4c4853, 0xfff4e3];
pub const TREE_COAT: [u32; 3] = [0x246442, 0x55a567, 0xffd26a];
pub const GRIFFIN_COAT: [u32; 3] = [0xe8a68f, 0xf3cbad, 0xfffefd];
pub const PIKACHU_COAT: [u32; 3] = [0xffcf31, 0xffdf55, 0xe65a40];
pub const FROG_CAT_COAT: [u32; 3] = [0xc1db4c, 0xf6f5ef, 0x287987];
pub const CHIP_COAT: [u32; 3] = [0x975830, 0xffdbaa, 0x493730];
pub const DALE_COAT: [u32; 3] = [0xbb743d, 0xffe0b0, 0xa63d38];
pub const EVE_COAT: [u32; 3] = [0xf2f8fd, 0xb8cbdd, 0x62dbff];
pub const GIZMO_COAT: [u32; 3] = [0xaa6646, 0xf5e6d5, 0x633c2d];
pub const WALL_E_COAT: [u32; 3] = [0xc88821, 0x7b7468, 0x344954];
pub const RADIO_COAT: [u32; 3] = [0x9e5e37, 0xf3ddad, 0xffc971];
pub const COATS: [([&str; 3], u32, u32, u32); 27] = [
    (
        ["Уголёк", "Coal", "Angliukas"],
        0x323049,
        0x4c4563,
        0xceea89,
    ),
    (
        ["Янтарь", "Amber", "Gintaras"],
        0x29232c,
        0x514150,
        0xffbd66,
    ),
    (
        ["Рыжик", "Ginger", "Imbieras"],
        0xd88745,
        0xffd294,
        0x769c63,
    ),
    (
        ["Калико", "Calico", "Trispalvis"],
        0xf9ead5,
        0xd98650,
        0xb5ca63,
    ),
    (
        ["Серый с белым", "Gray and white", "Pilkas ir baltas"],
        0x798398,
        0xf5eddc,
        0xffc674,
    ),
    (
        ["Серебро", "Silver", "Sidabras"],
        0xc3cbd6,
        0xebf1f3,
        0x74c9a8,
    ),
    (["Мокко", "Mocha", "Moka"], 0x9d816e, 0xe9c9ae, 0x8cceee),
    (["Луна", "Moon", "Mėnulis"], 0x7886a6, 0xa9b8d5, 0x8ddde8),
    (
        ["Персик", "Peach", "Persikas"],
        0xe6a692,
        0xffdcbd,
        0xa0c679,
    ),
    (
        ["Сиамский", "Siamese", "Siamo katinas"],
        0xe6c6a9,
        0x69505c,
        0x83c6fa,
    ),
    (
        ["Белоснежка", "Snow White", "Snieguolė"],
        0xf5eee9,
        0xd6c6d9,
        0x9dbdfc,
    ),
    (
        ["Шоколад", "Chocolate", "Šokoladas"],
        0x65443e,
        0xa17467,
        0xffcf78,
    ),
    (
        ["Лаванда", "Lavender", "Levanda"],
        0x9284b1,
        0xc7b5d6,
        0xeed080,
    ),
    (
        ["Лисёнок", "Little fox", "Lapiukas"],
        0xbf624c,
        0xffdfb8,
        0xc7e186,
    ),
    (["Мята", "Mint", "Mėta"], 0x54867e, 0xa8d4b8, 0xffdb94),
    (
        [
            "Жёлтый кот в очках",
            "Yellow cat with glasses",
            "Geltonas katinas su akiniais",
        ],
        READER_COAT[0],
        READER_COAT[1],
        READER_COAT[2],
    ),
    (
        [
            "Чёрный кот с розой",
            "Black cat with a rose",
            "Juodas katinas su rože",
        ],
        ROSE_COAT[0],
        ROSE_COAT[1],
        ROSE_COAT[2],
    ),
    (
        [
            "Ёлка с гирляндой",
            "Christmas tree with lights",
            "Eglutė su girlianda",
        ],
        TREE_COAT[0],
        TREE_COAT[1],
        TREE_COAT[2],
    ),
    (
        ["Гриффин", "Griffin", "Grifinas"],
        GRIFFIN_COAT[0],
        GRIFFIN_COAT[1],
        GRIFFIN_COAT[2],
    ),
    (
        ["Спотифон", "Spotiphone", "Spotifonas"],
        RADIO_COAT[0],
        RADIO_COAT[1],
        RADIO_COAT[2],
    ),
    (
        ["WALL-E"; 3],
        WALL_E_COAT[0],
        WALL_E_COAT[1],
        WALL_E_COAT[2],
    ),
    (["Gremlins Gizmo"; 3], GIZMO_COAT[0], GIZMO_COAT[1], GIZMO_COAT[2]),
    (["EVE"; 3], EVE_COAT[0], EVE_COAT[1], EVE_COAT[2]),
    (["Чип", "Chip", "Čipas"], CHIP_COAT[0], CHIP_COAT[1], CHIP_COAT[2]),
    (["Чип и Дейл", "Chip and Dale", "Čipas ir Deilas"], DALE_COAT[0], DALE_COAT[1], DALE_COAT[2]),
    (["Квакошка", "Frog Cat", "Katė-varlytė"], FROG_CAT_COAT[0], FROG_CAT_COAT[1], FROG_CAT_COAT[2]),
    (["Пикачу", "Pikachu", "Pikaču"], PIKACHU_COAT[0], PIKACHU_COAT[1], PIKACHU_COAT[2]),
];
pub fn coat_index(colors: &[u32]) -> Option<usize> {
    COATS.iter().position(|&(_, a, b, c)| colors[..3] == [a, b, c])
}

pub fn custom_dir() -> std::path::PathBuf {
    #[cfg(target_os = "macos")]
    let root = std::env::var_os("HOME").map(std::path::PathBuf::from)
        .unwrap_or_else(std::env::temp_dir).join("Library/Application Support/DesktopCat");
    #[cfg(not(target_os = "macos"))]
    let root = std::env::var_os("LOCALAPPDATA").map(std::path::PathBuf::from)
        .unwrap_or_else(std::env::temp_dir).join("DesktopCat");
    root.join("custom")
}
