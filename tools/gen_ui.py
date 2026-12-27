"""Writes HelixCore's three looks (Grimoire, Blood Moon, Azure) from one set of layouts.

The pixel art is the sprite kit of SupernaturalBloodlines (same owner, MIT). Each kit becomes one folder under
Pages/HelixCore: its sprites enlarged so that one texel is 3 UI pixels, a Kit.ui with its styles and text
colours, and the same eight layouts. A content mod makes its own look by copying a folder, repainting the
sprites and editing Kit.ui.

Usage: py tools/gen_ui.py [path to the kit folder holding grimoire/, bloodmoon/ and Azure's]
Needs Pillow. Text colours are picked per sprite and checked: the script fails under 4.5:1.
"""
import pathlib
import sys

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / "src/main/resources/Common/UI/Custom/Pages/HelixCore"
DEFAULT_SOURCE = (
    ROOT.parent
    / "SupernaturalBloodlines-MinecraftMod/src/main/resources/assets/supernaturalbloodlines/textures/gui/sprites/kit"
)
TEXEL = 3  # UI pixels per texel; files are written at twice that as @2x so they stay sharp

SPRITES = [
    "cover", "panel", "inset", "tooltip", "hud_pill", "key_badge_wide", "bar_track", "bar_fill",
    "button_normal", "button_hover", "button_pressed", "button_disabled",
    "button_primary_normal", "button_primary_hover", "button_primary_pressed", "button_primary_disabled",
    "tab", "tab_hover", "tab_selected", "tab_disabled", "slot", "slot_active",
    "wheel_cell_36", "wheel_cell_36_active", "node_on", "node_off", "node_selected", "rung_locked",
    "gem_red", "gem_blue", "gem_green", "gem_violet", "gem_gold", "task_claimed", "task_unavailable",
]

# folder, source kit, dark text, light text, accents to try for titles and numbers, muted texts to try
KITS = [
    ("Grimoire", "grimoire", "#2A1A10", "#F5ECCF", ["#7A1218", "#E3C16F"], ["#6A5236", "#D3C390"]),
    ("BloodMoon", "bloodmoon", "#07040A", "#FFF1EA", ["#FFD36B", "#8A211D"], ["#C9A7A5", "#4A1012"]),
    ("Azure", "azure", "#06222A", "#E6F3FB", ["#3FD0D6", "#0F3A44"], ["#8FB2C4", "#0F3A44"]),
]


def rgb(colour):
    return tuple(int(colour[i:i + 2], 16) for i in (1, 3, 5))


def luminance(colour):
    def channel(value):
        value /= 255
        return value / 12.92 if value <= 0.03928 else ((value + 0.055) / 1.055) ** 2.4

    r, g, b = (channel(v) for v in colour)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def contrast(a, b):
    high, low = sorted((luminance(a), luminance(b)), reverse=True)
    return (high + 0.05) / (low + 0.05)


def fill_of(image, under):
    """The colour text sits on: the middle of the sprite, over what is under it where it is clear."""
    r, g, b, a = image.convert("RGBA").getpixel((image.width // 2, image.height // 2))
    return tuple(round((c * a + u * (255 - a)) / 255) for c, u in zip((r, g, b), under))


def best(candidates, fill, floor, what):
    colour = max(candidates, key=lambda c: contrast(rgb(c), fill))
    ratio = contrast(rgb(colour), fill)
    if ratio < floor:
        raise SystemExit(f"{what}: best text {colour} is only {ratio:.2f}:1 on {fill}")
    return colour


def first_readable(candidates, fallback, fill):
    for colour in candidates:
        if contrast(rgb(colour), fill) >= 4.5:
            return colour
    return fallback


LAYOUTS = {}

LAYOUTS["Hub.ui"] = """$C = "../../../Common.ui";
$K = "Kit.ui";

// The character hub: a rail of tabs on the cover, and one page of cards.
$C.@PageOverlay {
  LayoutMode: Middle;

  Group #Table {
    Anchor: (Width: 1230, Height: 710);
    LayoutMode: Left;
    Background: $K.@Cover;
    Padding: (Full: 42);

    Group #Rail {
      Anchor: (Width: 180);
      LayoutMode: Top;

      Group #Tabs {
        LayoutMode: TopScrolling;
        ScrollbarStyle: $C.@DefaultScrollbarStyle;
        FlexWeight: 1;
      }

      TextButton #Wheel {
        Text: "Skill wheel";
        Style: $K.@ButtonStyle;
        Anchor: (Height: 40, Bottom: 6);
      }

      TextButton #Accessories {
        Text: "Accessories";
        Style: $K.@ButtonStyle;
        Anchor: (Height: 40, Bottom: 6);
      }

      TextButton #CloseButton {
        Text: "Close";
        Style: $K.@ButtonStyle;
        Anchor: (Height: 40);
      }
    }

    Group {
      Anchor: (Width: 14);
    }

    Group #Main {
      FlexWeight: 1;
      LayoutMode: Top;
      Background: $K.@Panel;
      Padding: (Horizontal: 26, Vertical: 22);

      Group #Head {
        LayoutMode: Left;
        Anchor: (Height: 78);

        Group {
          FlexWeight: 1;
          LayoutMode: Top;

          Label #Title {
            Text: "";
            Anchor: (Height: 44);
            Style: (FontSize: 30, RenderBold: true, TextColor: $K.@Title, VerticalAlignment: Center);
          }

          Label #Subtitle {
            Text: "";
            Anchor: (Height: 24);
            Style: (FontSize: 14, TextColor: $K.@Muted, VerticalAlignment: Center);
          }
        }

        Group {
          Anchor: (Width: 280);
          LayoutMode: Top;

          Label #Numeral {
            Text: "";
            Anchor: (Height: 52);
            Style: (FontSize: 46, RenderBold: true, TextColor: $K.@Title, HorizontalAlignment: End, VerticalAlignment: Center);
          }

          Label #NumeralLabel {
            Text: "";
            Anchor: (Height: 20);
            Style: (FontSize: 12, RenderUppercase: true, TextColor: $K.@Muted, HorizontalAlignment: End, VerticalAlignment: Center);
          }
        }
      }

      Group #Bars {
        LayoutMode: Top;
      }

      Label #Notice {
        Text: "";
        Anchor: (Height: 26, Top: 4);
        Style: (FontSize: 14, RenderBold: true, TextColor: $K.@Title, VerticalAlignment: Center);
      }

      Group {
        FlexWeight: 1;
        LayoutMode: TopScrolling;
        ScrollbarStyle: $C.@DefaultScrollbarStyle;

        Group #Cards {
          LayoutMode: LeftCenterWrap;
        }
      }
    }
  }
}

$C.@BackButton {}
"""

LAYOUTS["HubTab.ui"] = """$K = "Kit.ui";

// One tab of the rail. The chosen tab is disabled, and the kit draws a disabled tab as the selected one.
Group {
  Anchor: (Height: 46);

  TextButton #Button {
    Text: "";
    Style: $K.@TabStyle;
    Anchor: (Left: 0, Top: 0, Width: 180, Height: 40);
  }
}
"""

BAR = """$K = "Kit.ui";

// COMMENT The server sets the width of #Fill.
Group {
  LayoutMode: Left;
  Anchor: (Height: 38);
LEAD
  Group {
    Anchor: (Width: 150, Height: 36, Right: 8);
    Background: $K.@Pill;

    Label #Name {
      Text: "";
      Anchor: (Full: 0);
      Style: (FontSize: 12, RenderBold: true, TextColor: $K.@OnPill, HorizontalAlignment: Center, VerticalAlignment: Center);
    }
  }

  Group {
    Anchor: (Width: TRACK, Height: 24, Top: 6);

    Group #Track {
      Anchor: (Left: 0, Top: 0, Width: TRACK, Height: 24);
      Background: $K.@BarTrack;
    }

    Group #Fill {
      Anchor: (Left: 6, Top: 6, Width: 0, Height: 12);
      Background: $K.@BarFill;
    }
  }

  Label #Value {
    Text: "";
    Anchor: (Width: 96, Left: 10);
    Style: (FontSize: 13, RenderBold: true, TextColor: VALUE, VerticalAlignment: Center);
  }
}
"""

LAYOUTS["HubBar.ui"] = (
    BAR.replace("COMMENT", "One bar of the hub: an energy, or experience.")
    .replace("LEAD", "")
    .replace("TRACK", "320")
    .replace("VALUE", "$K.@Ink")
)

LAYOUTS["HudBar.ui"] = (
    BAR.replace("COMMENT", "One energy bar of the HUD, pushed to the right edge.")
    .replace("LEAD", "\n  Group {\n    FlexWeight: 1;\n  }\n")
    .replace("TRACK", "240")
    .replace("VALUE", "$K.@OnWorld")
)

MARKS = "".join(
    f"""
        Group #{name} {{
          Anchor: (Left: 0, Top: 0, Width: {size}, Height: {size});
          Background: "{sprite}.png";
          Visible: false;
        }}
"""
    for name, sprite, size in [
        ("GemRed", "gem_red", 33),
        ("GemBlue", "gem_blue", 33),
        ("GemGreen", "gem_green", 33),
        ("GemViolet", "gem_violet", 33),
        ("GemGold", "gem_gold", 33),
        ("Done", "task_claimed", 30),
        ("Lock", "task_unavailable", 30),
    ]
)

LAYOUTS["HubCard.ui"] = """$C = "../../../Common.ui";
$K = "Kit.ui";

// One card. The mark top left is its kind (a gem), or that it is done, or that it is locked.
Group {
  Anchor: (Width: 284, Height: 160);
  Padding: (Full: 4);

  Group #Face {
    Anchor: (Full: 0);
    LayoutMode: Top;
    Background: $K.@Inset;
    Padding: (Horizontal: 14, Vertical: 12);

    Group {
      LayoutMode: Left;
      Anchor: (Height: 34);

      Group {
        Anchor: (Width: 40, Height: 33);
MARKS      }

      Label #Title {
        Text: "";
        FlexWeight: 1;
        Style: (FontSize: 16, RenderBold: true, TextColor: $K.@InkInset, VerticalAlignment: Center);
      }

      Label #Corner {
        Text: "";
        Anchor: (Width: 92);
        Style: (FontSize: 14, RenderBold: true, TextColor: $K.@TitleInset, HorizontalAlignment: End, VerticalAlignment: Center);
      }
    }

    Label #Body {
      Text: "";
      FlexWeight: 1;
      Style: (FontSize: 13, TextColor: $K.@InkInset, Wrap: true);
    }

    Group #Typing {
      LayoutMode: Left;
      Anchor: (Height: 32);
      Visible: false;

      $C.@TextField #Input {
        FlexWeight: 1;
      }
    }

    Group {
      LayoutMode: Left;
      Anchor: (Height: 38);

      Label #Note {
        Text: "";
        FlexWeight: 1;
        Style: (FontSize: 12, RenderBold: true, RenderUppercase: true, TextColor: $K.@MutedInset, VerticalAlignment: Center);
      }

      TextButton #Act {
        Text: "";
        Visible: false;
        Style: $K.@PrimaryStyle;
        Anchor: (Width: 112, Height: 38);
      }
    }
  }
}
""".replace("MARKS", MARKS)

LAYOUTS["Notice.ui"] = """$K = "Kit.ui";

// The one notice a player sees at a time, top centre: a level gained, a quest claimed.
Group {
  LayoutMode: Top;

  Group {
    LayoutMode: Center;
    Anchor: (Top: 70, Height: 96);

    Group {
      Anchor: (Width: 440, Height: 96);
      LayoutMode: Top;
      Background: $K.@Tooltip;
      Padding: (Horizontal: 22, Vertical: 16);

      Label #NoticeTitle {
        Text: "";
        Anchor: (Height: 30);
        Style: (FontSize: 20, RenderBold: true, TextColor: $K.@TitleTooltip, HorizontalAlignment: Center, VerticalAlignment: Center);
      }

      Label #NoticeBody {
        Text: "";
        FlexWeight: 1;
        Style: (FontSize: 14, TextColor: $K.@InkTooltip, HorizontalAlignment: Center, Wrap: true);
      }
    }
  }
}
"""

LAYOUTS["SlotHud.ui"] = """// The combat HUD, bottom right: energy bars over six ability slots.
Group {

  Group {
    LayoutMode: Top;
    Anchor: (Bottom: 24, Right: 24, Width: 560);

    Group #Bars {
      LayoutMode: Top;
      Anchor: (Bottom: 6);
    }

    Group #Slots {
      LayoutMode: Left;
      Anchor: (Height: 128);
    }
  }
}
"""

LAYOUTS["SlotCell.ui"] = """$K = "Kit.ui";

// One ability slot of the HUD: its icon (or its name, if it has none), its key, and under it its name or what
// it is doing. The slot is lit while the ability is ready or switched on.
Group {
  Anchor: (Width: 92, Height: 128);
  Padding: (Horizontal: 4);

  Group {
    Anchor: (Left: 0, Top: 0, Width: 84, Height: 84);

    Group #Off {
      Anchor: (Left: 0, Top: 0, Width: 84, Height: 84);
      Background: "slot.png";
    }

    Group #On {
      Anchor: (Left: 0, Top: 0, Width: 84, Height: 84);
      Background: "slot_active.png";
      Visible: false;
    }

    Group #Icon {
      Anchor: (Left: 18, Top: 18, Width: 48, Height: 48);
      Visible: false;
    }

    Label #Label {
      Text: "";
      Anchor: (Left: 15, Top: 15, Width: 54, Height: 54);
      Style: (FontSize: 11, RenderBold: true, TextColor: $K.@OnSlot, HorizontalAlignment: Center, VerticalAlignment: Center, Wrap: true);
    }
  }

  Group {
    Anchor: (Left: 44, Top: 55, Width: 44, Height: 33);
    Background: $K.@KeyBadge;

    Label #Key {
      Text: "";
      Anchor: (Full: 0);
      Style: (FontSize: 11, RenderBold: true, TextColor: $K.@OnKey, HorizontalAlignment: Center, VerticalAlignment: Center);
    }
  }

  Group {
    Anchor: (Left: 0, Top: 90, Width: 84, Height: 36);
    Background: $K.@Pill;

    Label #Name {
      Text: "";
      Anchor: (Full: 0);
      Style: (FontSize: 11, RenderBold: true, TextColor: $K.@OnPill, HorizontalAlignment: Center, VerticalAlignment: Center);
    }
  }
}
"""


LAYOUTS["Wheel.ui"] = """$C = "../../../Common.ui";
$K = "Kit.ui";

// The skill wheel: three rings on the left, the power under the mouse on the right.
$C.@PageOverlay {
  LayoutMode: Middle;

  Group {
    Anchor: (Width: 1230, Height: 810);
    LayoutMode: Left;

    Group {
      Anchor: (Width: 756);
      LayoutMode: Top;

      Group {
        Anchor: (Width: 756, Height: 756);

        Group {
          Anchor: (Left: 0, Top: 0, Width: 756, Height: 756);
          Background: "wheel_rings.png";
        }

        Group #Cells {
          Anchor: (Left: 0, Top: 0, Width: 756, Height: 756);
        }
      }

      Group {
        LayoutMode: Left;
        Anchor: (Height: 40, Top: 10);

        Group {
          FlexWeight: 1;
        }

        TextButton #Prev {
          Text: "Previous page";
          Style: $K.@ButtonStyle;
          Anchor: (Width: 170, Height: 40, Right: 8);
        }

        TextButton #Next {
          Text: "Next page";
          Style: $K.@ButtonStyle;
          Anchor: (Width: 170, Height: 40);
        }

        Group {
          FlexWeight: 1;
        }
      }
    }

    Group {
      Anchor: (Width: 30);
    }

    Group {
      Anchor: (Width: 444, Height: 640);
      LayoutMode: Top;
      Background: $K.@Panel;
      Padding: (Horizontal: 26, Vertical: 22);

      Label #DetailTitle {
        Text: "";
        Anchor: (Height: 36);
        Style: (FontSize: 22, RenderBold: true, TextColor: $K.@Title, VerticalAlignment: Center);
      }

      Label #DetailKind {
        Text: "";
        Anchor: (Height: 24);
        Style: (FontSize: 14, TextColor: $K.@Muted, VerticalAlignment: Center);
      }

      Label #DetailAbout {
        Text: "";
        Anchor: (Height: 62, Top: 6);
        Style: (FontSize: 14, TextColor: $K.@Ink, Wrap: true);
      }

      Label #DetailHow {
        Text: "";
        Anchor: (Height: 30, Top: 4);
        Style: (FontSize: 15, RenderBold: true, TextColor: $K.@Ink, VerticalAlignment: Center);
      }

      Label #DetailCost {
        Text: "";
        Anchor: (Height: 24);
        Style: (FontSize: 14, TextColor: $K.@Ink, VerticalAlignment: Center);
      }

      Label #DetailState {
        Text: "";
        Anchor: (Height: 30, Top: 10);
        Style: (FontSize: 15, RenderBold: true, TextColor: $K.@Title, VerticalAlignment: Center);
      }

      Label #DetailSlot {
        Text: "";
        Anchor: (Height: 24);
        Style: (FontSize: 14, TextColor: $K.@Muted, VerticalAlignment: Center);
      }

      Label #DetailMastery {
        Text: "";
        Anchor: (Height: 24);
        Style: (FontSize: 14, TextColor: $K.@Muted, VerticalAlignment: Center);
      }

      Label #DetailMode {
        Text: "";
        Anchor: (Height: 24);
        Style: (FontSize: 14, RenderBold: true, TextColor: $K.@Ink, VerticalAlignment: Center);
      }

      TextButton #NextMode {
        Text: "Next mode";
        Visible: false;
        Style: $K.@ButtonStyle;
        Anchor: (Width: 160, Height: 38, Top: 4);
      }

      TextButton #Upgrades {
        Text: "Upgrades";
        Visible: false;
        Style: $K.@PrimaryStyle;
        Anchor: (Width: 160, Height: 38, Top: 6);
      }

      Label #Info {
        Text: "";
        FlexWeight: 1;
        Anchor: (Top: 14);
        Style: (FontSize: 14, TextColor: $K.@Ink, Wrap: true);
      }

      Group #Picker {
        LayoutMode: LeftCenterWrap;
        Visible: false;
        Anchor: (Height: 132);
PUTS
        TextButton #CancelPick {
          Text: "Cancel";
          Style: $K.@ButtonStyle;
          Anchor: (Width: 124, Height: 40, Right: 6, Bottom: 6);
        }
      }

      TextButton #CloseButton {
        Text: "Close";
        Style: $K.@ButtonStyle;
        Anchor: (Height: 40, Top: 8);
      }
    }
  }
}

$C.@BackButton {}
""".replace("PUTS", "".join(f"""
        TextButton #Put{slot} {{
          Text: "Slot {slot}";
          Style: $K.@PrimaryStyle;
          Anchor: (Width: 124, Height: 40, Right: 6, Bottom: 6);
        }}
""" for slot in range(1, 7)))

LAYOUTS["WheelCell.ui"] = """$K = "Kit.ui";

// One power on the outer ring: its icon (or its name, if it has none) and, under it, what it is doing.
Group {
  Anchor: (Left: 0, Top: 0, Width: 108, Height: 108);

  Button #Button {
    Anchor: (Left: 0, Top: 0, Width: 108, Height: 108);
    Style: $K.@CellStyle;

    Group #Icon {
      Anchor: (Left: 6, Top: 6, Width: 96, Height: 96);
      Visible: false;
    }

    Label #Label {
      Text: "";
      Anchor: (Left: 14, Top: 14, Width: 80, Height: 80);
      Style: (FontSize: 12, RenderBold: true, TextColor: $K.@OnCell, HorizontalAlignment: Center, VerticalAlignment: Center, Wrap: true);
    }

    Group #BadgeBox {
      Anchor: (Left: 12, Top: 74, Width: 84, Height: 34);
      Background: $K.@Pill;
      Visible: false;

      Label #Badge {
        Text: "";
        Anchor: (Full: 0);
        Style: (FontSize: 11, RenderBold: true, TextColor: $K.@OnPill, HorizontalAlignment: Center, VerticalAlignment: Center);
      }
    }
  }
}
"""

LAYOUTS["WheelChip.ui"] = """$K = "Kit.ui";

// One category or group on the inner rings. The chosen one is disabled, which the kit draws as selected.
Group {
  Anchor: (Left: 0, Top: 0, Width: 132, Height: 36);

  TextButton #Button {
    Text: "";
    Style: $K.@TabStyle;
    Anchor: (Full: 0);
  }
}
"""

LAYOUTS["Tree.ui"] = """$C = "../../../Common.ui";
$K = "Kit.ui";

// A skill tree: a window onto the map of its nodes on the left, the chosen node on the right.
$C.@PageOverlay {
  LayoutMode: Middle;

  Group #Table {
    Anchor: (Width: 1310, Height: 790);
    LayoutMode: Left;
    Background: $K.@Cover;
    Padding: (Full: 42);

    Group {
      Anchor: (Width: 750);
      LayoutMode: Top;

      Group {
        LayoutMode: Left;
        Anchor: (Height: 44);

        Label #Title {
          Text: "";
          FlexWeight: 1;
          Style: (FontSize: 22, RenderBold: true, TextColor: $K.@OnCover, VerticalAlignment: Center);
        }

        Label #Progress {
          Text: "";
          Anchor: (Width: 120);
          Style: (FontSize: 16, RenderBold: true, TextColor: $K.@OnCover, HorizontalAlignment: End, VerticalAlignment: Center);
        }

        Label #Points {
          Text: "";
          Anchor: (Width: 190);
          Style: (FontSize: 14, TextColor: $K.@OnCover, HorizontalAlignment: End, VerticalAlignment: Center);
        }
      }

      Group {
        Anchor: (Width: 750, Height: 600);
        Background: $K.@Panel;

        Group #Lines {
          Anchor: (Left: 0, Top: 0, Width: 750, Height: 600);
        }

        Group #Nodes {
          Anchor: (Left: 0, Top: 0, Width: 750, Height: 600);
        }
      }

      Group {
        LayoutMode: Left;
        Anchor: (Height: 40, Top: 10);
PANS
        Group {
          FlexWeight: 1;
        }

        TextButton #Back {
          Text: "Back";
          Style: $K.@ButtonStyle;
          Anchor: (Width: 110, Height: 40);
        }
      }
    }

    Group {
      Anchor: (Width: 18);
    }

    Group {
      FlexWeight: 1;
      LayoutMode: Top;
      Background: $K.@Panel;
      Padding: (Horizontal: 26, Vertical: 22);

      Label #DetailTitle {
        Text: "";
        Anchor: (Height: 36);
        Style: (FontSize: 22, RenderBold: true, TextColor: $K.@Title, VerticalAlignment: Center);
      }

      Label #DetailBody {
        Text: "";
        Anchor: (Height: 110, Bottom: 8);
        Style: (FontSize: 14, TextColor: $K.@Ink, Wrap: true);
      }
FACTS
      Label #Notice {
        Text: "";
        FlexWeight: 1;
        Anchor: (Top: 12);
        Style: (FontSize: 14, RenderBold: true, TextColor: $K.@Title, Wrap: true);
      }

      TextButton #Buy {
        Text: "";
        Visible: false;
        Style: $K.@PrimaryStyle;
        Anchor: (Height: 44);
      }
    }
  }
}

$C.@BackButton {}
""".replace("PANS", '\n        TextButton #PanLeft {\n          Text: "Left";\n          Style: $K.@ButtonStyle;\n          Anchor: (Width: 110, Height: 40, Right: 6);\n        }\n\n        TextButton #PanUp {\n          Text: "Up";\n          Style: $K.@ButtonStyle;\n          Anchor: (Width: 110, Height: 40, Right: 6);\n        }\n\n        TextButton #PanDown {\n          Text: "Down";\n          Style: $K.@ButtonStyle;\n          Anchor: (Width: 110, Height: 40, Right: 6);\n        }\n\n        TextButton #PanRight {\n          Text: "Right";\n          Style: $K.@ButtonStyle;\n          Anchor: (Width: 110, Height: 40, Right: 6);\n        }\n').replace("FACTS", '\n      Label #Fact1 {\n        Text: "";\n        Anchor: (Height: 24);\n        Style: (FontSize: 14, TextColor: $K.@Ink, VerticalAlignment: Center);\n      }\n\n      Label #Fact2 {\n        Text: "";\n        Anchor: (Height: 24);\n        Style: (FontSize: 14, TextColor: $K.@Ink, VerticalAlignment: Center);\n      }\n\n      Label #Fact3 {\n        Text: "";\n        Anchor: (Height: 24);\n        Style: (FontSize: 14, TextColor: $K.@Ink, VerticalAlignment: Center);\n      }\n\n      Label #Fact4 {\n        Text: "";\n        Anchor: (Height: 24);\n        Style: (FontSize: 14, TextColor: $K.@Ink, VerticalAlignment: Center);\n      }\n\n      Label #Fact5 {\n        Text: "";\n        Anchor: (Height: 24);\n        Style: (FontSize: 14, TextColor: $K.@Ink, VerticalAlignment: Center);\n      }\n\n      Label #Fact6 {\n        Text: "";\n        Anchor: (Height: 24);\n        Style: (FontSize: 14, TextColor: $K.@Ink, VerticalAlignment: Center);\n      }\n')

LAYOUTS["TreeNode.ui"] = """$K = "Kit.ui";

// One node of a skill tree in its place on the map: the medallion, and its name under it. A bought node is the
// lit medallion, a locked one carries a lock, the chosen one a ring; the pill on it is its ranks or its cost.
Group {
  Anchor: (Left: 0, Top: 0, Width: 150, Height: 150);

  Button #Button {
    Anchor: (Left: 24, Top: 0, Width: 102, Height: 102);
    Style: $K.@NodeStyle;

    Group #On {
      Anchor: (Left: 0, Top: 0, Width: 102, Height: 102);
      Background: "node_on.png";
      Visible: false;
    }

    Group #Sel {
      Anchor: (Left: 0, Top: 0, Width: 102, Height: 102);
      Background: "node_selected.png";
      Visible: false;
    }

    Group #Icon {
      Anchor: (Left: 27, Top: 27, Width: 48, Height: 48);
      Visible: false;
    }

    Group #Lock {
      Anchor: (Left: 66, Top: 0, Width: 36, Height: 36);
      Background: "rung_locked.png";
      Visible: false;
    }

    Group #BadgeBox {
      Anchor: (Left: 21, Top: 70, Width: 60, Height: 34);
      Background: $K.@Pill;
      Visible: false;

      Label #Badge {
        Text: "";
        Anchor: (Full: 0);
        Style: (FontSize: 11, RenderBold: true, TextColor: $K.@OnPill, HorizontalAlignment: Center, VerticalAlignment: Center);
      }
    }
  }

  Label #Name {
    Text: "";
    Anchor: (Left: 0, Top: 106, Width: 150, Height: 40);
    Style: (FontSize: 12, RenderBold: true, TextColor: $K.@Ink, HorizontalAlignment: Center, Wrap: true);
  }
}
"""

LAYOUTS["TreeLink.ui"] = """$K = "Kit.ui";

// One straight piece of a line between two nodes. The server sets where it is and how long.
Group {
  Anchor: (Left: 0, Top: 0, Width: 6, Height: 6);

  Group #Dim {
    Anchor: (Full: 0);
    Background: $K.@LineDim;
  }

  Group #Lit {
    Anchor: (Full: 0);
    Background: $K.@LineLit;
    Visible: false;
  }
}
"""

LAYOUTS["RacePicker.ui"] = """$C = "../../../Common.ui";
$K = "Kit.ui";

// The first choice of a character: a race, then whatever its genes leave open.
$C.@PageOverlay {
  LayoutMode: Middle;

  Group #Table {
    Anchor: (Width: 580, Height: 660);
    LayoutMode: Top;
    Background: $K.@Cover;
    Padding: (Full: 42);

    Label #Heading {
      Text: "Choose your race";
      Anchor: (Height: 44, Bottom: 8);
      Style: (FontSize: 22, RenderBold: true, TextColor: $K.@OnCover, HorizontalAlignment: Center, VerticalAlignment: Center);
    }

    Group {
      FlexWeight: 1;
      LayoutMode: Top;
      Background: $K.@Panel;
      Padding: (Horizontal: 24, Vertical: 20);

      Label #Info {
        Text: "";
        Anchor: (Height: 120, Bottom: 10);
        Style: (FontSize: 14, TextColor: $K.@Ink, Wrap: true);
      }

      Group #List {
        LayoutMode: TopScrolling;
        FlexWeight: 1;
      }
    }
  }
}

$C.@BackButton {}
"""

LAYOUTS["RaceRow.ui"] = """$K = "Kit.ui";

// One race, or one choice a race leaves open.
Group {
  LayoutMode: Left;
  Anchor: (Height: 48);

  // Shown only for a choice that gives a colour.
  Group #Swatch {
    Visible: false;
    Anchor: (Width: 42, Height: 42, Right: 8);
  }

  TextButton #Button {
    Text: "";
    Style: $K.@ButtonStyle;
    FlexWeight: 1;
    Anchor: (Height: 42);
  }
}
"""

LAYOUTS["Accessories.ui"] = """$C = "../../../Common.ui";
$K = "Kit.ui";

// The slot look follows CORE - Custom Inventory (CC0), whose slot textures these are.
@SlotStyle = ItemGridStyle(
  SlotSize: 74,
  SlotIconSize: 64,
  SlotSpacing: 2,
  SlotBackground: "Slot.png",
  DurabilityBar: "DurabilityBar.png",
  DurabilityBarBackground: "DurabilityBarBackground.png",
  DurabilityBarAnchor: (Bottom: 10, Left: 13, Width: 48, Height: 2),
  DurabilityBarColorStart: #a63232,
  DurabilityBarColorEnd: #63b649
);

// The accessory slots over the player's own items: drag between the two.
$C.@PageOverlay {
  LayoutMode: Middle;

  Group #Table {
    Anchor: (Width: 836, Height: 810);
    LayoutMode: Top;
    Background: $K.@Cover;
    Padding: (Full: 42);

    Label {
      Text: "Accessories";
      Anchor: (Height: 44, Bottom: 8);
      Style: (FontSize: 22, RenderBold: true, TextColor: $K.@OnCover, HorizontalAlignment: Center, VerticalAlignment: Center);
    }

    Group {
      FlexWeight: 1;
      LayoutMode: Top;
      Background: $K.@Panel;
      Padding: (Horizontal: 34, Vertical: 20);

      Label #Info {
        Text: "";
        Anchor: (Height: 40, Bottom: 6);
        Style: (FontSize: 14, TextColor: $K.@Ink, Wrap: true);
      }

      Label #Names {
        Text: "";
        Anchor: (Height: 22, Bottom: 6);
        Style: (FontSize: 13, RenderBold: true, TextColor: $K.@Title, VerticalAlignment: Center);
      }

      ItemGrid #AccessoryGrid {
        Anchor: (Height: 80, Bottom: 14);
        SlotsPerRow: 9;
        InventorySectionId: -1071;
        AreItemsDraggable: true;
        RenderItemQualityBackground: true;
        InfoDisplay: Tooltip;
        Style: @SlotStyle;
      }

      Label {
        Text: "Your items";
        Anchor: (Height: 22, Bottom: 6);
        Style: (FontSize: 13, RenderBold: true, TextColor: $K.@Title, VerticalAlignment: Center);
      }

      ItemGrid #BagGrid {
        Anchor: (Height: 390);
        SlotsPerRow: 9;
        InventorySectionId: -1072;
        AreItemsDraggable: true;
        RenderItemQualityBackground: true;
        InfoDisplay: Tooltip;
        Style: @SlotStyle;
      }
    }
  }
}

$C.@BackButton {}
"""

LAYOUTS["Drill.ui"] = """$C = "../../../Common.ui";
$K = "Kit.ui";

// A training drill: a track of cells, and under it the button to strike or the four keys of a sequence.
$C.@PageOverlay {
  LayoutMode: Middle;

  Group #Table {
    Anchor: (Width: 900, Height: 480);
    LayoutMode: Top;
    Background: $K.@Cover;
    Padding: (Full: 42);

    Label #Title {
      Text: "";
      Anchor: (Height: 40);
      Style: (FontSize: 22, RenderBold: true, TextColor: $K.@OnCover, HorizontalAlignment: Center, VerticalAlignment: Center);
    }

    Label #Status {
      Text: "";
      Anchor: (Height: 28);
      Style: (FontSize: 14, TextColor: $K.@OnCover, HorizontalAlignment: Center, VerticalAlignment: Center);
    }

    Group {
      LayoutMode: Center;
      Anchor: (Height: 40);

      Group #Time {
        Anchor: (Width: 420, Height: 38);
        LayoutMode: Top;
      }
    }

    Group {
      LayoutMode: Center;
      Anchor: (Height: 76, Top: 6);

      Group #Track {
        Anchor: (Width: 750, Height: 76);
        LayoutMode: Left;
      }
    }

    Label #Result {
      Text: "";
      Anchor: (Height: 48);
      Style: (FontSize: 18, RenderBold: true, TextColor: $K.@OnCover, HorizontalAlignment: Center, VerticalAlignment: Center);
    }

    Group {
      LayoutMode: Center;
      Anchor: (Height: 48);

      TextButton #Strike {
        Text: "Strike";
        Style: $K.@PrimaryStyle;
        Anchor: (Width: 300, Height: 48);
      }

      Group #Keys {
        Anchor: (Width: 496, Height: 48);
        LayoutMode: Left;
        Visible: false;
KEYS
      }

      TextButton #Again {
        Text: "Train again";
        Visible: false;
        Style: $K.@PrimaryStyle;
        Anchor: (Width: 300, Height: 48);
      }
    }

    Group {
      FlexWeight: 1;
    }

    Group {
      LayoutMode: Center;
      Anchor: (Height: 44);

      TextButton #Close {
        Text: "Leave";
        Style: $K.@ButtonStyle;
        Anchor: (Width: 180, Height: 44);
      }
    }
  }
}
""".replace("KEYS", "".join(
    f'\n        TextButton #Key{key} {{\n          Text: "{key + 1}";\n          Style: $K.@ButtonStyle;\n'
    f"          Anchor: (Width: 118, Height: 48, Right: 6);\n        }}\n"
    for key in range(4)))

LAYOUTS["DrillCell.ui"] = """$K = "Kit.ui";

// One cell of a drill's track. The marker sits over it; a lit cell is a target or a key already pressed.
Group {
  Anchor: (Width: 50, Height: 76);

  Group #Marker {
    Anchor: (Left: 17, Top: 0, Width: 12, Height: 12);
    Background: $K.@OnCover;
    Visible: false;
  }

  Group #Box {
    Anchor: (Left: 0, Top: 18, Width: 46, Height: 54);
    Background: $K.@Inset;

    Group #Good {
      Anchor: (Left: 9, Top: 33, Width: 28, Height: 12);
      Background: $K.@MutedInset;
      Visible: false;
    }

    Group #Perfect {
      Anchor: (Left: 9, Top: 9, Width: 28, Height: 36);
      Background: $K.@TitleInset;
      Visible: false;
    }

    Label #Glyph {
      Text: "";
      Anchor: (Left: 0, Top: 0, Width: 46, Height: 54);
      Style: (FontSize: 22, RenderBold: true, TextColor: $K.@InkInset, HorizontalAlignment: Center, VerticalAlignment: Center);
    }
  }
}
"""

# the line between two nodes of a tree: not yet bought, and bought
LINES = {
    "grimoire": ("#BBA874", "#7A1218"),
    "bloodmoon": ("#5E2A38", "#FFD36B"),
    "azure": ("#2A5370", "#3FD0D6"),
}

# hub, inner ring, the two outer rings, their edges; then how opaque the rings are over the world
RINGS = {
    "grimoire": ("#260A0A", "#4A1717", "#D3C390", "#B8903A", 235),
    "bloodmoon": ("#07040A", "#10060A", "#1D0B13", "#5E2A38", 225),
    "azure": ("#06121F", "#0F2338", "#12293F", "#2A5370", 225),
}


def rings(kit):
    """The three rings of the wheel, drawn one texel per pixel: radii as in the Skill Wheel W3 design."""
    hub, inner, outer, edge, alpha = RINGS[kit]
    size = 252
    image = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    for y in range(size):
        for x in range(size):
            d = ((x - 125.5) ** 2 + (y - 125.5) ** 2) ** 0.5
            colour = None
            if d < 17:
                colour = hub
            elif 19 <= d < 49:
                colour = inner
            elif 52 <= d < 86 or 88 <= d < 126:
                colour = outer
            if colour and any(abs(d - r) < 0.75 for r in (17, 19, 49, 52, 86, 88, 125.5)):
                colour = edge
            if colour:
                image.putpixel((x, y), rgb(colour) + (alpha,))
    return image


def button(name, prefix, label, disabled):
    def state(sprite, style):
        return f'(Background: PatchStyle(TexturePath: "{prefix}_{sprite}.png", Border: {6 * TEXEL}), LabelStyle: {style})'

    return f"""@{name} = TextButtonStyle(
  Default: {state("normal", label)},
  Hovered: {state("hover", label)},
  Pressed: {state("pressed", label)},
  Disabled: {state("disabled", disabled)},
  Sounds: $C.@ButtonSounds,
);
"""


def kit_ui(colours):
    def label(colour):
        return (
            f"LabelStyle(FontSize: 14, TextColor: {colour}, RenderBold: true, HorizontalAlignment: Center,"
            " VerticalAlignment: Center)"
        )

    def tab(sprite, style):
        return (
            f'(Background: PatchStyle(TexturePath: "{sprite}.png", HorizontalBorder: {6 * TEXEL},'
            f" VerticalBorder: {4 * TEXEL}), LabelStyle: {style})"
        )

    lines = ['$C = "../../../Common.ui";', "", "// The styles and text colours of this look. Written by tools/gen_ui.py.", ""]
    lines += [f"@{name} = {value};" for name, value in colours.items() if not name.startswith("_")]
    lines += [
        "",
        f'@Cover = PatchStyle(TexturePath: "cover.png", Border: {13 * TEXEL});',
        f'@Panel = PatchStyle(TexturePath: "panel.png", Border: {6 * TEXEL});',
        f'@Inset = PatchStyle(TexturePath: "inset.png", Border: {3 * TEXEL});',
        f'@Tooltip = PatchStyle(TexturePath: "tooltip.png", Border: {5 * TEXEL});',
        f'@Pill = PatchStyle(TexturePath: "hud_pill.png", HorizontalBorder: {7 * TEXEL}, VerticalBorder: {4 * TEXEL});',
        f'@KeyBadge = PatchStyle(TexturePath: "key_badge_wide.png", HorizontalBorder: {6 * TEXEL}, VerticalBorder: {4 * TEXEL});',
        f'@BarTrack = PatchStyle(TexturePath: "bar_track.png", HorizontalBorder: {3 * TEXEL}, VerticalBorder: {2 * TEXEL});',
        f'@BarFill = PatchStyle(TexturePath: "bar_fill.png", HorizontalBorder: {1 * TEXEL}, VerticalBorder: 0);',
        "",
        f"@ButtonLabel = {label(colours['_button'])};",
        f"@ButtonDisabledLabel = {label(colours['_buttonDisabled'])};",
        f"@PrimaryLabel = {label(colours['_primary'])};",
        f"@PrimaryDisabledLabel = {label(colours['_primaryDisabled'])};",
        f"@TabLabel = {label(colours['_tab'])};",
        f"@TabSelectedLabel = {label(colours['_tabSelected'])};",
        "",
        button("ButtonStyle", "button", "@ButtonLabel", "@ButtonDisabledLabel"),
        button("PrimaryStyle", "button_primary", "@PrimaryLabel", "@PrimaryDisabledLabel"),
        "@CellStyle = ButtonStyle(",
        '  Default: (Background: PatchStyle(TexturePath: "wheel_cell_36.png")),',
        '  Hovered: (Background: PatchStyle(TexturePath: "wheel_cell_36_active.png")),',
        '  Pressed: (Background: PatchStyle(TexturePath: "wheel_cell_36_active.png")),',
        '  Disabled: (Background: PatchStyle(TexturePath: "wheel_cell_36.png")),',
        "  Sounds: $C.@ButtonSounds,",
        ");",
        "",
        "@NodeStyle = ButtonStyle(",
        '  Default: (Background: PatchStyle(TexturePath: "node_off.png")),',
        '  Hovered: (Background: PatchStyle(TexturePath: "node_selected.png")),',
        '  Pressed: (Background: PatchStyle(TexturePath: "node_selected.png")),',
        '  Disabled: (Background: PatchStyle(TexturePath: "node_off.png")),',
        "  Sounds: $C.@ButtonSounds,",
        ");",
        "",
        "@TabStyle = TextButtonStyle(",
        f"  Default: {tab('tab', '@TabLabel')},",
        f"  Hovered: {tab('tab_hover', '@TabLabel')},",
        f"  Pressed: {tab('tab_selected', '@TabSelectedLabel')},",
        f"  Disabled: {tab('tab_selected', '@TabSelectedLabel')},",
        "  Sounds: $C.@ButtonSounds,",
        ");",
        "",
    ]
    return "\n".join(lines)


def main():
    source = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT_SOURCE
    # The icons an ability can name: 16 texels for the HUD, 32 for the wheel. They belong to no look.
    # Only the ones already here are redrawn, as the source mod adds its own; to add one, create its file first.
    for size in ("16", "32"):
        icons = OUT / "Icons" / size
        icons.mkdir(parents=True, exist_ok=True)
        for png in sorted((source.parent / "icons" / size).glob("*.png")):
            out = icons / f"{png.stem}@2x.png"
            if not out.exists():
                continue
            image = Image.open(png).convert("RGBA")
            image.resize((image.width * TEXEL * 2, image.height * TEXEL * 2), Image.NEAREST).save(out)
    for folder, kit, dark, light, accents, muteds in KITS:
        out = OUT / folder
        out.mkdir(parents=True, exist_ok=True)
        art = source / kit
        if not art.is_dir():
            # SupernaturalBloodlines names its third kit differently: the one no look here is named after.
            (art,) = (d for d in source.iterdir() if d.name not in ("grimoire", "bloodmoon", "shared"))
        images = {}
        for sprite in SPRITES:
            image = Image.open(art / f"{sprite}.png").convert("RGBA")
            images[sprite] = image
            big = image.resize((image.width * TEXEL * 2, image.height * TEXEL * 2), Image.NEAREST)
            big.save(out / f"{sprite}@2x.png")

        cover = fill_of(images["cover"], (0, 0, 0))
        fills = {
            "panel": fill_of(images["panel"], cover),
            "inset": fill_of(images["inset"], cover),
            "tooltip": fill_of(images["tooltip"], cover),
        }

        def text(sprite, under=cover, floor=4.5):
            return best([dark, light], fill_of(images[sprite], under), floor, f"{folder} {sprite}")

        colours = {}
        for suffix, sprite in (("", "panel"), ("Inset", "inset"), ("Tooltip", "tooltip")):
            ink = best([dark, light], fills[sprite], 4.5, f"{folder} {sprite}")
            colours["Ink" + suffix] = ink
            colours["Title" + suffix] = first_readable(accents, ink, fills[sprite])
            colours["Muted" + suffix] = first_readable(muteds, ink, fills[sprite])
        colours["OnPill"] = text("hud_pill")
        colours["OnSlot"] = text("slot")
        colours["OnCell"] = text("wheel_cell_36")
        colours["OnCover"] = best([dark, light], cover, 4.5, f"{folder} cover")
        colours["LineDim"], colours["LineLit"] = LINES[kit]
        colours["OnKey"] = text("key_badge_wide", fill_of(images["slot"], cover))
        colours["OnWorld"] = "#FFFFFF"  # over the game itself; nothing to measure against
        colours["_button"] = text("button_normal", fills["panel"])
        colours["_buttonDisabled"] = text("button_disabled", fills["panel"], 3)
        colours["_primary"] = text("button_primary_normal", fills["inset"])
        colours["_primaryDisabled"] = text("button_primary_disabled", fills["inset"], 3)
        colours["_tab"] = text("tab")
        colours["_tabSelected"] = text("tab_selected")
        # The lit slot must still carry the same text as the unlit one.
        best([colours["OnSlot"]], fill_of(images["slot_active"], cover), 4.5, f"{folder} slot_active")

        ring = rings(kit)
        ring.resize((ring.width * TEXEL * 2, ring.height * TEXEL * 2), Image.NEAREST).save(out / "wheel_rings@2x.png")
        # The item slots of the accessories page are the same in every look; a layout names them beside itself.
        for texture in sorted((OUT / "Textures").glob("*.png")):
            (out / texture.name).write_bytes(texture.read_bytes())
        (out / "Kit.ui").write_text(kit_ui(colours), encoding="utf-8", newline="\n")
        for name, layout in LAYOUTS.items():
            assert layout.count("{") == layout.count("}"), name
            (out / name).write_text(layout, encoding="utf-8", newline="\n")
        print(folder, {k: v for k, v in colours.items()})


if __name__ == "__main__":
    main()
