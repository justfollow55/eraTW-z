package com.eratw.port.android.textzone

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eratw.port.core.host.ConsoleOption
import kotlin.math.roundToInt

/**
 * 插画交互地图上的单个地标锚点定义（纯 JVM，零 Android 依赖）。
 *
 * [nx] / [ny] 为归一化坐标 `[0f..1f]`，严格对应 16:9 手绘地图上的真实建筑/地标位置。
 */
internal data class MapPinSpec(
    val id: String,
    val label: String,
    val roomIds: List<Int>,
    val labelKeywords: List<String> = emptyList(),
    val nx: Float,
    val ny: Float,
)

/** 一张统一画风的 16:9 插画地图定义。 */
internal data class IllustratedMapDef(
    val id: String,
    val title: String,
    val assetPath: String,
    val headingKeywords: List<String>,
    val roomIdRange: IntRange,
    val pins: List<MapPinSpec>,
)

/** 解析后的可交互地标锚点（绑定当前可提交按钮、当前位置高亮与在室人物）。 */
internal data class ResolvedMapPin(
    val spec: MapPinSpec,
    val option: ConsoleOption?,
    val isCurrentRoom: Boolean,
    val occupants: List<VmRoomOccupant>,
)

/** 解析后的插画地图视图模型。 */
internal data class ResolvedIllustratedMap(
    val def: IllustratedMapDef,
    val pins: List<ResolvedMapPin>,
    val matchedReachableCount: Int,
)

/**
 * 内置插画地图目录与当前画面匹配器（纯 JVM，可独立单测）。
 *
 * 匹配优先级：
 * 1. `mapLines` 标题显式命中子区域名（如 `神社周边`、`博丽神社`、`命莲寺`、`人里`、`红魔馆`）；
 * 2. 可达选项（`mapOptions + actionOptions`）房间 ID 命中重合度最高（至少命中 >= 2 处）；
 * 3. `currentLocationId` 落在该区域 ID 段且至少有 1 个可达地标锚点。
 */
internal object IllustratedMapCatalog {

    val HAKUREI_SURROUNDINGS = IllustratedMapDef(
        id = "hakurei_surroundings",
        title = "博丽神社 · 神社周边",
        assetPath = "maps/map_hakurei_surroundings.jpg",
        headingKeywords = listOf("神社周边", "神社周辺", "博丽神社周边", "博麗神社周辺"),
        roomIdRange = 1..70,
        pins = listOf(
            MapPinSpec("hs_approach", "参道", listOf(22), listOf("参道"), 0.55f, 0.80f),
            MapPinSpec("hs_torii", "鸟居", listOf(1), listOf("鸟居", "鳥居"), 0.56f, 0.65f),
            MapPinSpec("hs_grounds", "境内", listOf(2, 3, 5), listOf("境内", "赛钱", "賽銭"), 0.51f, 0.49f),
            MapPinSpec("hs_main", "本殿/起居", listOf(9, 4, 7, 8, 10, 11, 15, 55), listOf("起居室", "居間", "本堂", "本殿"), 0.48f, 0.30f),
            MapPinSpec("hs_bath_chg", "温泉·更衣", listOf(23), listOf("温泉・更衣", "温泉・脱衣", "更衣间", "脱衣所"), 0.26f, 0.53f),
            MapPinSpec("hs_onsen", "温泉", listOf(24, 57), listOf("温泉"), 0.14f, 0.69f),
            MapPinSpec("hs_ruins_front", "梦幻遗迹前", listOf(36), listOf("梦幻遗迹前", "夢幻遺跡前", "遗迹前"), 0.23f, 0.33f),
            MapPinSpec("hs_ruins_lab", "梦幻遗迹", listOf(49, 37, 38, 39, 40, 41, 42, 43, 44, 46, 47, 48, 50, 51), listOf("梦幻遗迹", "夢幻遺跡", "研究室"), 0.16f, 0.21f),
            MapPinSpec("hs_fairies", "三妖精之家", listOf(27, 29, 30, 31, 32, 33, 34, 35), listOf("三妖精"), 0.80f, 0.24f),
            MapPinSpec("hs_forest", "镇守之森", listOf(25), listOf("镇守之森", "鎮守の森"), 0.79f, 0.57f),
            MapPinSpec("hs_plaza", "大别墅/广场", listOf(68, 57, 58, 59, 60, 61, 62, 63, 64, 65, 66, 67, 69, 70), listOf("大广场", "大広場", "大别墅", "大別荘"), 0.83f, 0.79f),
        ),
    )

    val HAKUREI_SHRINE = IllustratedMapDef(
        id = "hakurei_shrine",
        title = "博丽神社 · 境内本殿",
        assetPath = "maps/map_hakurei_shrine.jpg",
        headingKeywords = listOf(
            "博丽神社前院", "博麗神社前院",
            "博丽神社-内部", "博麗神社-内部", "博丽神社·内部",
            "神社前院", "神社内部", "神社后院", "神社後院",
            "博丽神社", "博麗神社", "神社境内", "本殿",
        ),
        roomIdRange = 1..21,
        pins = listOf(
            MapPinSpec("hk_torii", "鸟居", listOf(1), listOf("鸟居", "鳥居"), 0.40f, 0.85f),
            MapPinSpec("hk_grounds", "境内", listOf(2), listOf("境内"), 0.40f, 0.69f),
            MapPinSpec("hk_basin", "手水舍", listOf(5), listOf("手水舎", "手水舍"), 0.28f, 0.66f),
            MapPinSpec("hk_box", "赛钱箱", listOf(3), listOf("赛钱箱", "賽銭箱"), 0.46f, 0.56f),
            MapPinSpec("hk_hall", "本堂", listOf(4), listOf("本堂"), 0.52f, 0.40f),
            MapPinSpec("hk_store", "物置/仓库", listOf(6, 17, 18, 19, 53), listOf("物置", "纳户", "納戸", "壁橱", "押入れ"), 0.14f, 0.56f),
            MapPinSpec("hk_bath", "浴室/更衣", listOf(12, 13, 14), listOf("脱衣所", "更衣", "風呂", "浴室", "厕所", "トイレ"), 0.13f, 0.41f),
            MapPinSpec("hk_living", "居间/台所", listOf(7, 8, 9, 10), listOf("土間", "土间", "台所", "厨房", "居間", "起居室", "縁側", "走廊"), 0.33f, 0.29f),
            MapPinSpec("hk_garden", "庭院", listOf(11), listOf("庭院", "庭"), 0.55f, 0.22f),
            MapPinSpec("hk_reimu", "灵梦私室", listOf(15, 54), listOf("霊夢私室", "灵梦私室", "虫笼", "虫かご"), 0.42f, 0.16f),
            MapPinSpec("hk_annex", "离间/和室", listOf(52, 55), listOf("離れ", "离间", "和室"), 0.79f, 0.29f),
            MapPinSpec("hk_moriya", "守矢分社", listOf(21), listOf("守矢"), 0.69f, 0.53f),
            MapPinSpec("hk_aunn", "阿吽栖处", listOf(56), listOf("あうん", "阿吽"), 0.76f, 0.61f),
            MapPinSpec("hk_shack", "破旧小屋", listOf(16), listOf("ボロ小屋", "破旧小屋"), 0.76f, 0.78f),
        ),
    )

    val MYOUREN_TEMPLE = IllustratedMapDef(
        id = "myouren_temple",
        title = "命莲寺 · 神灵庙",
        assetPath = "maps/map_myouren_temple.jpg",
        headingKeywords = listOf("命莲寺", "命蓮寺", "神灵庙", "神霊廟", "霊廟"),
        roomIdRange = 101..140,
        pins = listOf(
            MapPinSpec("my_gate", "山门", listOf(101), listOf("山門", "山门"), 0.51f, 0.76f),
            MapPinSpec("my_grounds", "境内", listOf(102), listOf("境内"), 0.38f, 0.60f),
            MapPinSpec("my_bell", "钟楼", listOf(122, 138), listOf("鐘楼", "钟楼"), 0.21f, 0.76f),
            MapPinSpec("my_hall", "本堂", listOf(103), listOf("本堂"), 0.52f, 0.39f),
            MapPinSpec("my_lecture", "讲堂", listOf(104), listOf("講堂", "讲堂"), 0.15f, 0.49f),
            MapPinSpec("my_sutra", "经藏", listOf(105), listOf("経蔵", "经藏"), 0.26f, 0.41f),
            MapPinSpec("my_garden", "后院", listOf(106), listOf("裏庭", "后院"), 0.34f, 0.28f),
            MapPinSpec("my_living", "居间/私室", listOf(107, 108, 109, 110, 111, 112, 113, 114, 115, 116, 117, 118, 119, 120, 136), listOf("居間", "居间", "縁側", "台所", "風呂", "私室", "離れ", "物置"), 0.27f, 0.18f),
            MapPinSpec("my_grave", "墓地", listOf(121), listOf("墓地"), 0.78f, 0.78f),
            MapPinSpec("my_maus_gate", "灵庙大门", listOf(123), listOf("霊廟大門", "灵庙大门"), 0.85f, 0.44f),
            MapPinSpec("my_maus_plaza", "灵庙广场", listOf(124, 125, 127, 128), listOf("霊廟広場", "灵庙广场"), 0.78f, 0.54f),
            MapPinSpec("my_dojo", "道场/枯山水", listOf(126, 129, 130, 131, 132, 133, 134, 135), listOf("道場", "道场", "枯山水"), 0.76f, 0.21f),
        ),
    )

    val HUMAN_VILLAGE = IllustratedMapDef(
        id = "human_village",
        title = "幻想乡 · 人里",
        assetPath = "maps/map_human_village.jpg",
        headingKeywords = listOf("人里", "人間の里", "人类村落"),
        roomIdRange = 201..285,
        pins = listOf(
            MapPinSpec("hv_gate", "人里之门", listOf(201), listOf("人里の門", "人里之门"), 0.50f, 0.85f),
            MapPinSpec("hv_square", "中央广场", listOf(202), listOf("中央広場", "中央广场"), 0.50f, 0.60f),
            MapPinSpec("hv_dragon", "龙神像", listOf(207), listOf("龍神像", "龙神像"), 0.50f, 0.47f),
            MapPinSpec("hv_geidontei", "鲵吞亭/酒屋", listOf(238, 211, 239), listOf("鯢呑亭", "鲵吞亭", "酒屋"), 0.26f, 0.70f),
            MapPinSpec("hv_suzunaan", "铃奈庵", listOf(213, 226), listOf("鈴奈庵", "铃奈庵"), 0.21f, 0.48f),
            MapPinSpec("hv_west", "西街/花店", listOf(206, 215, 216, 217), listOf("西通り", "西街", "花屋", "甘味"), 0.15f, 0.56f),
            MapPinSpec("hv_hieda", "稗田邸", listOf(221, 229), listOf("稗田邸", "阿求"), 0.23f, 0.24f),
            MapPinSpec("hv_school", "寺子屋/慧音", listOf(222, 224), listOf("寺子屋", "慧音"), 0.50f, 0.26f),
            MapPinSpec("hv_tower", "瞭望塔", listOf(220), listOf("物見櫓", "瞭望塔"), 0.71f, 0.24f),
            MapPinSpec("hv_bath", "钱汤", listOf(223, 228), listOf("銭湯", "钱汤", "浴場"), 0.81f, 0.32f),
            MapPinSpec("hv_east", "长屋前/东街", listOf(214, 204, 205, 219, 230, 231, 232, 233, 234, 235), listOf("長屋前", "长屋前", "東通り", "东街", "集会所"), 0.78f, 0.54f),
            MapPinSpec("hv_cafe", "咖啡馆/南街", listOf(212, 203, 218, 225, 227), listOf("カフェ", "咖啡", "南通り", "南街", "小料理"), 0.66f, 0.72f),
        ),
    )

    val SCARLET_MANSION = IllustratedMapDef(
        id = "scarlet_mansion",
        title = "雾之湖 · 红魔馆",
        assetPath = "maps/map_scarlet_mansion.jpg",
        headingKeywords = listOf("红魔馆", "紅魔館", "雾之湖", "霧の湖"),
        roomIdRange = 301..350,
        pins = listOf(
            MapPinSpec("sm_lake", "雾之湖", listOf(347, 348), listOf("霧の湖", "雾之湖"), 0.48f, 0.90f),
            MapPinSpec("sm_shore", "湖畔", listOf(343, 344, 345, 346), listOf("湖畔", "かまくら"), 0.61f, 0.84f),
            MapPinSpec("sm_abandoned", "废洋馆", listOf(334, 335, 336, 337, 338, 339, 340, 341, 342), listOf("廃洋館", "废洋馆"), 0.20f, 0.69f),
            MapPinSpec("sm_gate", "正门", listOf(301), listOf("正門", "正门"), 0.39f, 0.63f),
            MapPinSpec("sm_guard", "守卫小屋", listOf(303, 304, 305), listOf("守衛小屋", "守卫小屋", "納屋"), 0.50f, 0.65f),
            MapPinSpec("sm_garden", "庭院", listOf(302, 306, 307, 308), listOf("庭", "テラス", "露台"), 0.50f, 0.48f),
            MapPinSpec("sm_hall", "大厅", listOf(309, 315, 316, 324, 327), listOf("広間", "大厅", "応接間", "バルコニー"), 0.57f, 0.31f),
            MapPinSpec("sm_remilia", "蕾米莉亚私室", listOf(326, 320), listOf("レミリア", "蕾米莉亚", "咲夜"), 0.43f, 0.16f),
            MapPinSpec("sm_library", "图书馆", listOf(310, 311, 312), listOf("図書館", "图书馆", "パチュリー", "帕秋莉"), 0.27f, 0.34f),
            MapPinSpec("sm_dining", "食堂/厨房", listOf(313, 314), listOf("厨房", "食堂"), 0.35f, 0.28f),
            MapPinSpec("sm_bath", "大浴场", listOf(333, 332), listOf("大浴場", "大浴场", "脱衣所"), 0.78f, 0.36f),
            MapPinSpec("sm_corridor", "二楼走廊", listOf(319, 321, 322, 323, 330), listOf("二階廊下", "二楼走廊", "メイド", "女仆"), 0.85f, 0.48f),
            MapPinSpec("sm_basement", "地下室", listOf(331, 328, 329), listOf("地下室", "地下廊下", "倉庫", "仓库"), 0.78f, 0.64f),
        ),
    )

    val GENSOKYO_WORLD = IllustratedMapDef(
        id = "gensokyo_world",
        title = "幻想乡 · 全景地图",
        assetPath = "maps/map_gensokyo_world.jpg",
        headingKeywords = listOf("外出", "幻想乡", "幻想郷", "大地图", "世界地图"),
        roomIdRange = 5000..5011,
        pins = listOf(
            MapPinSpec("gw_hakurei", "博丽神社", listOf(5000, 0), listOf("博丽神社", "博麗神社"), 0.85f, 0.72f),
            MapPinSpec("gw_village", "人里", listOf(5002, 2), listOf("人间之里", "人間の里", "人里"), 0.52f, 0.62f),
            MapPinSpec("gw_myouren", "命莲寺", listOf(5001, 1), listOf("命莲寺", "命蓮寺"), 0.72f, 0.48f),
            MapPinSpec("gw_bamboo", "迷途竹林", listOf(5004, 4), listOf("迷途竹林", "迷いの竹林", "永远亭", "永遠亭"), 0.35f, 0.82f),
            MapPinSpec("gw_forest", "魔法之森", listOf(5005, 5), listOf("魔法之森", "魔法森林", "魔法の森"), 0.28f, 0.56f),
            MapPinSpec("gw_scarlet", "红魔馆", listOf(5003, 3), listOf("雾之湖", "霧の湖", "红魔馆", "紅魔館"), 0.34f, 0.23f),
            MapPinSpec("gw_mt_foot", "妖怪之山(麓)", listOf(5007, 7), listOf("山麓", "妖怪之山 (山麓)"), 0.50f, 0.34f),
            MapPinSpec("gw_mt_summit", "妖怪之山(顶)", listOf(5008, 8), listOf("山顶", "山頂", "妖怪之山 (山頂)", "守矢神社"), 0.52f, 0.24f),
            MapPinSpec("gw_heaven", "天界", listOf(8832, 6089), listOf("天界", "有顶天"), 0.66f, 0.16f),
            MapPinSpec("gw_nether", "三途川/冥界", listOf(5006, 6), listOf("三途", "冥界", "白玉楼"), 0.12f, 0.44f),
            MapPinSpec("gw_underworld", "地底", listOf(5009, 9), listOf("地底", "地灵殿", "旧地狱"), 0.12f, 0.80f),
            MapPinSpec("gw_lunar", "月之都", listOf(5010, 10), listOf("月之都", "月都", "梦之世界", "夢の世界"), 0.88f, 0.19f),
            MapPinSpec("gw_makai", "魔界", listOf(5011, 11), listOf("魔界"), 0.91f, 0.46f),
        ),
    )

    val BAMBOO_FOREST = IllustratedMapDef(
        id = "bamboo_forest",
        title = "迷途竹林 · 永远亭",
        assetPath = "maps/map_bamboo_forest.jpg",
        headingKeywords = listOf("迷途竹林", "迷いの竹林", "永远亭", "永遠亭", "太阳花田", "太陽の畑"),
        roomIdRange = 401..466,
        pins = listOf(
            MapPinSpec("bf_entry", "竹林入口", listOf(447), listOf("竹林入口"), 0.49f, 0.85f),
            MapPinSpec("bf_lost", "迷途小道", listOf(434, 435), listOf("迷いの小道", "迷途小道", "井戸", "井"), 0.46f, 0.67f),
            MapPinSpec("bf_slanted", "斜角竹林", listOf(433), listOf("斜角の竹林", "斜角竹林"), 0.65f, 0.56f),
            MapPinSpec("bf_eientei", "永远亭", listOf(401, 403, 404, 405, 406, 407, 408, 409, 410, 411, 412, 413, 414, 415, 416, 417, 418, 419, 420, 421, 422, 424, 426, 427, 428, 430), listOf("永遠亭", "永远亭"), 0.51f, 0.26f),
            MapPinSpec("bf_rabbit", "兔之洞穴", listOf(431, 432), listOf("兎の洞穴", "兔之洞穴", "影狼"), 0.78f, 0.27f),
            MapPinSpec("bf_mystia", "夜雀屋台", listOf(443, 444), listOf("夜雀", "ミスティア"), 0.21f, 0.49f),
            MapPinSpec("bf_mokou", "妹红之家", listOf(445, 446), listOf("妹紅", "妹红"), 0.23f, 0.75f),
            MapPinSpec("bf_nameless", "无名之丘", listOf(436, 437), listOf("無名の丘", "无名之丘", "メディスン"), 0.20f, 0.26f),
            MapPinSpec("bf_sunflower", "太阳花田", listOf(438, 439), listOf("太陽の畑", "太阳花田", "ラルバ"), 0.81f, 0.58f),
            MapPinSpec("bf_mugenkan", "梦幻馆", listOf(450, 451, 452, 453, 454, 455, 456, 457, 458, 459, 460, 461, 462, 463, 464, 465, 466), listOf("夢幻館", "梦幻馆", "幽香"), 0.84f, 0.78f),
        ),
    )

    val SUB_DOLL_HOUSE = IllustratedMapDef(
        id = "sub_doll_house",
        title = "人偶之馆 · 馆内",
        assetPath = "maps/map_sub_doll_house.jpg",
        headingKeywords = listOf("人偶之馆", "人形の館", "人形の洋館", "人偶的洋馆", "人偶馆"),
        roomIdRange = 520..531,
        pins = listOf(
            MapPinSpec("dh_front", "馆前", listOf(520), listOf("人形の館前", "人偶之馆前", "馆前"), 0.45f, 0.80f),
            MapPinSpec("dh_lab", "研究室", listOf(524), listOf("研究室"), 0.29f, 0.59f),
            MapPinSpec("dh_living", "客厅", listOf(525), listOf("リビング", "客厅"), 0.70f, 0.67f),
            MapPinSpec("dh_floor2", "二楼", listOf(530), listOf("二階", "二楼"), 0.52f, 0.43f),
            MapPinSpec("dh_balcony", "阳台", listOf(529), listOf("バルコニー", "阳台"), 0.65f, 0.41f),
            MapPinSpec("dh_alice", "爱丽丝私室", listOf(521), listOf("アリス", "爱丽丝"), 0.49f, 0.31f),
            MapPinSpec("dh_shinki", "神绮私室", listOf(522), listOf("神綺", "神绮"), 0.76f, 0.41f),
            MapPinSpec("dh_yumeko", "梦子私室", listOf(523), listOf("夢子", "梦子"), 0.29f, 0.33f),
            MapPinSpec("dh_bath", "浴室", listOf(526), listOf("風呂", "浴室"), 0.39f, 0.28f),
            MapPinSpec("dh_storage", "仓库", listOf(528), listOf("倉庫", "仓库"), 0.58f, 0.16f),
            MapPinSpec("dh_empty", "空房间", listOf(531), listOf("空き部屋", "空房"), 0.63f, 0.29f),
        ),
    )

    val MAGIC_FOREST = IllustratedMapDef(
        id = "magic_forest",
        title = "魔法之森 · 魔法店与人偶馆",
        assetPath = "maps/map_magic_forest.jpg",
        headingKeywords = listOf("魔法之森", "魔法森林", "魔法の森", "香霖堂", "雾雨魔法店", "霧雨魔法店"),
        roomIdRange = 501..541,
        pins = listOf(
            MapPinSpec("mf_entry", "森林入口", listOf(501), listOf("森林入口", "森入り口", "入口"), 0.50f, 0.84f),
            MapPinSpec("mf_kourindou", "香霖堂", listOf(502), listOf("香霖堂"), 0.25f, 0.72f),
            MapPinSpec("mf_cross", "分岔路/广场", listOf(503, 508), listOf("分かれ道", "分岔路", "魔法の広場", "魔法广场"), 0.50f, 0.52f),
            MapPinSpec("mf_mushroom", "蘑菇群生地", listOf(507), listOf("キノコ", "蘑菇"), 0.36f, 0.47f),
            MapPinSpec("mf_marisa", "雾雨魔法店", listOf(510, 511, 512, 513, 514, 515), listOf("霧雨魔法店", "雾雨魔法店", "魔理沙"), 0.54f, 0.26f),
            MapPinSpec("mf_alice", "人偶之馆", listOf(520, 521, 522, 523, 524, 525, 526, 528, 529, 530, 531), listOf("人形の館", "人偶之馆", "人偶馆", "アリス"), 0.80f, 0.29f),
            MapPinSpec("mf_ellen", "艾伦魔法店", listOf(534, 535, 536, 537), listOf("エレン", "艾伦"), 0.67f, 0.53f),
            MapPinSpec("mf_bigtree", "古木大树", listOf(540, 541), listOf("古木の大樹", "古木大树", "朱鷺子"), 0.84f, 0.76f),
            MapPinSpec("mf_muenzuka", "无缘冢", listOf(506), listOf("無縁塚", "无缘冢"), 0.19f, 0.23f),
            MapPinSpec("mf_saishi", "再思之道", listOf(509), listOf("再思の道", "再思之道"), 0.16f, 0.51f),
        ),
    )

    val SUB_HAKUGYOKUROU = IllustratedMapDef(
        id = "sub_hakugyokurou_interior",
        title = "白玉楼 · 庭园与宅邸",
        assetPath = "maps/map_sub_hakugyokurou_interior.jpg",
        headingKeywords = listOf("白玉楼", "西行妖"),
        roomIdRange = 620..639,
        pins = listOf(
            MapPinSpec("hb_gate", "冥界之门", listOf(620), listOf("冥界の門", "冥界之门"), 0.38f, 0.77f),
            MapPinSpec("hb_kitchen", "厨房", listOf(626), listOf("台所", "厨房"), 0.26f, 0.56f),
            MapPinSpec("hb_bath", "浴室", listOf(627), listOf("風呂", "浴室"), 0.16f, 0.47f),
            MapPinSpec("hb_hall", "走廊/居间", listOf(622, 625, 628), listOf("廊下", "走廊", "居間", "居间", "空室"), 0.56f, 0.49f),
            MapPinSpec("hb_youmu", "妖梦私室", listOf(624), listOf("妖夢", "妖梦"), 0.26f, 0.28f),
            MapPinSpec("hb_yuyuko", "幽幽子私室", listOf(623), listOf("幽々子", "幽幽子"), 0.50f, 0.24f),
            MapPinSpec("hb_garden", "庭院", listOf(621), listOf("庭院", "庭"), 0.70f, 0.76f),
            MapPinSpec("hb_saigyou", "西行妖", listOf(629), listOf("西行妖"), 0.82f, 0.58f),
            MapPinSpec("hb_yakumo", "八云邸方向", listOf(630, 631, 632, 633, 634, 635, 636, 637, 638, 639), listOf("八雲邸", "八云邸"), 0.78f, 0.20f),
        ),
    )

    val NETHERWORLD = IllustratedMapDef(
        id = "netherworld",
        title = "三途川 · 冥界与白玉楼",
        assetPath = "maps/map_netherworld.jpg",
        headingKeywords = listOf("三途", "冥界", "彼岸", "是非曲直", "畜生界"),
        roomIdRange = 601..655,
        pins = listOf(
            MapPinSpec("nw_chuuyuu", "中有之道", listOf(601), listOf("中有の道", "中有之道"), 0.56f, 0.82f),
            MapPinSpec("nw_sanzu", "三途川/赛之河原", listOf(602, 603), listOf("賽の河原", "赛之河原", "積石塚", "三途"), 0.34f, 0.73f),
            MapPinSpec("nw_hell", "地狱/畜生界", listOf(605, 606, 607, 608, 609, 640, 641, 642, 643, 644, 645, 646, 647, 648, 650, 651, 652, 653, 654, 655), listOf("地獄", "地狱", "畜生"), 0.14f, 0.77f),
            MapPinSpec("nw_higan", "彼岸", listOf(604), listOf("彼岸"), 0.23f, 0.53f),
            MapPinSpec("nw_ministry", "是非曲直厅", listOf(610, 612, 613, 614, 615, 616, 617, 618), listOf("是非曲直庁", "是非曲直厅", "法廷", "映姫"), 0.31f, 0.31f),
            MapPinSpec("nw_gate", "冥界之门", listOf(620), listOf("冥界の門", "冥界之门"), 0.53f, 0.58f),
            MapPinSpec("nw_haku", "白玉楼", listOf(621, 622, 623, 624, 625, 626, 627, 628), listOf("白玉楼", "幽々子", "妖夢"), 0.67f, 0.31f),
            MapPinSpec("nw_saigyou", "西行妖", listOf(629), listOf("西行妖"), 0.78f, 0.17f),
            MapPinSpec("nw_yakumo", "八云邸", listOf(630, 631, 632, 633, 634, 635, 636, 637, 638, 639), listOf("八雲邸", "八云邸", "紫"), 0.81f, 0.68f),
        ),
    )

    val YOUKAI_MOUNTAIN_FOOT = IllustratedMapDef(
        id = "youkai_mountain_foot",
        title = "妖怪之山 · 山麓与玄武泽",
        assetPath = "maps/map_youkai_mountain_foot.jpg",
        headingKeywords = listOf("山麓", "樹海道", "树海道", "玄武之泽", "玄武の沢", "间歇泉", "間欠泉"),
        roomIdRange = 701..762,
        pins = listOf(
            MapPinSpec("yf_entry", "树海道入口", listOf(701, 702), listOf("樹海道", "树海道", "沢へ続く"), 0.44f, 0.83f),
            MapPinSpec("yf_genbu", "玄武之泽", listOf(703), listOf("玄武の沢", "玄武之泽"), 0.25f, 0.58f),
            MapPinSpec("yf_kappa", "河童基地", listOf(704, 706), listOf("河童", "厄神"), 0.33f, 0.40f),
            MapPinSpec("yf_mid", "山道中腹/休憩所", listOf(705, 707, 711), listOf("中腹", "分岐点", "休憩所"), 0.48f, 0.51f),
            MapPinSpec("yf_pond", "大蛤蟆之池", listOf(708, 709, 710), listOf("大蝦蟇", "大蛤蟆", "リリー", "猫の里"), 0.58f, 0.32f),
            MapPinSpec("yf_aki", "秋姐妹之家", listOf(715, 716, 717, 718, 719), listOf("秋姉妹", "秋姐妹"), 0.74f, 0.74f),
            MapPinSpec("yf_geyser", "间歇泉中心", listOf(712), listOf("間欠泉", "间歇泉"), 0.84f, 0.52f),
            MapPinSpec("yf_hermit", "仙人宅邸", listOf(720, 721, 722, 723, 724, 725, 726, 727, 728, 729, 730), listOf("仙人の屋敷", "仙人宅邸", "華扇"), 0.82f, 0.23f),
            MapPinSpec("yf_sanctuary", "圣域/山顶道", listOf(731, 732, 733, 734, 735, 736, 737, 738, 739, 740, 741, 742, 743, 744, 745, 746, 747, 748, 749, 750, 751, 752, 753, 754, 755, 756, 757, 758, 759, 760, 761, 762), listOf("圣域", "山頂への道", "山顶道", "深奥"), 0.16f, 0.22f),
        ),
    )

    val YOUKAI_MOUNTAIN_SUMMIT = IllustratedMapDef(
        id = "youkai_mountain_summit",
        title = "妖怪之山 · 守矢神社与天界",
        assetPath = "maps/map_youkai_mountain_summit.jpg",
        headingKeywords = listOf("山顶", "山頂", "守矢神社", "天界", "有顶天", "虹龍洞", "虹龙洞"),
        roomIdRange = 801..874,
        pins = listOf(
            MapPinSpec("ys_entry", "山顶入口", listOf(801), listOf("山頂入り口", "山顶入口"), 0.53f, 0.85f),
            MapPinSpec("ys_bridge", "吊桥", listOf(802), listOf("橋", "吊桥"), 0.40f, 0.73f),
            MapPinSpec("ys_waterfall", "九天瀑布", listOf(806), listOf("滝の裏", "九天"), 0.17f, 0.74f),
            MapPinSpec("ys_cable", "索道站", listOf(803), listOf("索道駅", "索道站"), 0.16f, 0.42f),
            MapPinSpec("ys_tengu", "天狗山居/绝景", listOf(805, 807, 808, 809, 810), listOf("頂上", "椛宅", "文宅", "果宅", "山小屋"), 0.31f, 0.27f),
            MapPinSpec("ys_torii", "守矢神社鸟居", listOf(804, 811), listOf("守矢神社鳥居", "守矢神社鸟居", "境内"), 0.48f, 0.48f),
            MapPinSpec("ys_moriya", "守矢本殿", listOf(812, 813, 815, 816, 817, 818, 819, 820, 821, 822, 823, 824, 825, 826), listOf("本殿", "社務所", "神奈子", "諏訪子", "早苗"), 0.60f, 0.32f),
            MapPinSpec("ys_lake", "山之湖", listOf(814), listOf("湖畔", "山之湖"), 0.68f, 0.54f),
            MapPinSpec("ys_cave", "虹龙洞", listOf(851, 852, 853, 854, 855, 856, 860, 861, 862, 863, 864, 865, 866, 867, 868, 869, 870, 871, 872, 873, 874), listOf("虹龍洞", "虹龙洞", "百々世", "龙宅"), 0.82f, 0.68f),
            MapPinSpec("ys_heaven", "天界/比那名居邸", listOf(830, 831, 832, 833, 834, 835, 836, 837, 838, 839, 840, 841, 842), listOf("玄雲海", "比那名居", "有頂天", "桃園", "天子"), 0.84f, 0.18f),
        ),
    )

    val SUB_THREE_FAIRIES = IllustratedMapDef(
        id = "sub_three_fairies",
        title = "三妖精之家 · 树屋内部",
        assetPath = "maps/map_sub_three_fairies.jpg",
        headingKeywords = listOf("三妖精之家", "三妖精の家", "三妖精"),
        roomIdRange = 27..35,
        pins = listOf(
            MapPinSpec("tf_basement", "地下室", listOf(35), listOf("地下室"), 0.36f, 0.80f),
            MapPinSpec("tf_kitchen", "厨房", listOf(29), listOf("厨房", "台所"), 0.26f, 0.52f),
            MapPinSpec("tf_hall", "大厅", listOf(27), listOf("大厅", "広間"), 0.50f, 0.56f),
            MapPinSpec("tf_bath", "澡堂", listOf(30), listOf("澡堂", "風呂", "浴室"), 0.74f, 0.56f),
            MapPinSpec("tf_corridor", "二层走廊", listOf(31), listOf("二层走廊", "二階廊下"), 0.45f, 0.27f),
            MapPinSpec("tf_sunny", "桑尼私室", listOf(32), listOf("桑尼", "サニー"), 0.27f, 0.24f),
            MapPinSpec("tf_luna", "露娜私室", listOf(33), listOf("露娜", "ルナ"), 0.58f, 0.20f),
            MapPinSpec("tf_star", "斯塔私室", listOf(34), listOf("斯塔", "スター"), 0.73f, 0.27f),
        ),
    )

    val SUB_DREAM_RUINS = IllustratedMapDef(
        id = "sub_dream_ruins",
        title = "梦幻遗迹 · 概率空间移动船",
        assetPath = "maps/map_sub_dream_ruins.jpg",
        headingKeywords = listOf("梦幻遗迹", "夢幻遺跡", "概率空间"),
        roomIdRange = 36..51,
        pins = listOf(
            MapPinSpec("dr_front", "遗迹前", listOf(36), listOf("遗迹前", "遺跡前"), 0.39f, 0.78f),
            MapPinSpec("dr_corridor1", "一楼通路", listOf(37), listOf("一楼通路", "一階通路", "通路"), 0.48f, 0.62f),
            MapPinSpec("dr_storage", "仓库", listOf(51), listOf("仓库", "倉庫"), 0.19f, 0.66f),
            MapPinSpec("dr_lab", "研究室/资料室", listOf(49, 48, 50), listOf("研究室", "资料室", "資料室"), 0.27f, 0.40f),
            MapPinSpec("dr_corridor2", "二楼/卫浴", listOf(46, 38, 39, 40), listOf("二楼通路", "二階通路", "洗面所", "浴室", "厕所", "トイレ"), 0.52f, 0.48f),
            MapPinSpec("dr_dining", "食堂/调理室", listOf(41, 42), listOf("食堂", "談話室", "调理室", "調理室"), 0.76f, 0.56f),
            MapPinSpec("dr_yumemi", "梦美私室", listOf(43), listOf("梦美", "夢美"), 0.40f, 0.22f),
            MapPinSpec("dr_chiyuri", "千百合私室", listOf(44), listOf("千百合", "ちゆり"), 0.76f, 0.30f),
            MapPinSpec("dr_bridge", "舰桥", listOf(47), listOf("舰桥", "艦橋"), 0.59f, 0.24f),
        ),
    )

    val SUB_GRAND_VILLA = IllustratedMapDef(
        id = "sub_grand_villa",
        title = "大别墅 · 室内总览",
        assetPath = "maps/map_sub_grand_villa.jpg",
        headingKeywords = listOf("大别墅", "大別荘", "宴会厅", "大温泉", "大客厅"),
        roomIdRange = 57..70,
        pins = listOf(
            MapPinSpec("gv_earth", "地之间", listOf(61), listOf("地の間", "地之间"), 0.19f, 0.30f),
            MapPinSpec("gv_water", "水之间", listOf(62), listOf("水の間", "水之间"), 0.26f, 0.22f),
            MapPinSpec("gv_fire", "火之间", listOf(63), listOf("火の間", "火之间"), 0.34f, 0.16f),
            MapPinSpec("gv_master", "大主卧", listOf(58), listOf("大主卧"), 0.50f, 0.17f),
            MapPinSpec("gv_wind", "风之间", listOf(64), listOf("风の間", "风之间", "風の間"), 0.65f, 0.19f),
            MapPinSpec("gv_light", "光之间", listOf(65), listOf("光の間", "光之间"), 0.74f, 0.26f),
            MapPinSpec("gv_dark", "暗之间", listOf(66), listOf("暗の間", "暗之间"), 0.83f, 0.35f),
            MapPinSpec("gv_onsen", "大温泉", listOf(57), listOf("大温泉"), 0.24f, 0.56f),
            MapPinSpec("gv_kitchen", "大厨房", listOf(59), listOf("大厨房"), 0.37f, 0.40f),
            MapPinSpec("gv_living", "大客厅", listOf(60), listOf("大客厅"), 0.52f, 0.48f),
            MapPinSpec("gv_banquet", "宴会厅", listOf(67), listOf("宴会厅"), 0.68f, 0.52f),
            MapPinSpec("gv_plaza", "大广场", listOf(68), listOf("大广场", "大広場"), 0.48f, 0.72f),
            MapPinSpec("gv_sendai", "先代小屋", listOf(69), listOf("先代巫女", "先代"), 0.14f, 0.79f),
            MapPinSpec("gv_beizi", "贝子居处", listOf(70), listOf("贝子"), 0.85f, 0.79f),
        ),
    )

    val SUB_SCARLET_INTERIOR = IllustratedMapDef(
        id = "sub_scarlet_interior",
        title = "红魔馆 · 馆内",
        assetPath = "maps/map_sub_scarlet_interior.jpg",
        headingKeywords = listOf(
            "红魔馆馆内", "紅魔館館内", "红魔馆内部", "红魔馆·馆内",
            "红魔馆一楼", "红魔馆二楼", "红魔馆地下",
            "红魔馆·一楼", "红魔馆·二楼", "红魔馆·地下",
            "紅魔館一階", "紅魔館二階", "紅魔館地下",
            "大图书馆", "大図書館", "大浴场", "大浴場",
        ),
        roomIdRange = 309..333,
        pins = listOf(
            MapPinSpec("si_library", "大图书馆", listOf(310, 311, 312), listOf("図書館", "图书馆", "パチュリー", "帕秋莉", "小悪魔", "小恶魔"), 0.22f, 0.56f),
            MapPinSpec("si_hall", "大厅/会客室", listOf(309, 315, 316), listOf("広間", "大厅", "応接間", "会客室", "一階トイレ"), 0.50f, 0.56f),
            MapPinSpec("si_dining", "食堂/厨房", listOf(313, 314), listOf("厨房", "食堂"), 0.76f, 0.53f),
            MapPinSpec("si_basement", "地下室/仓库", listOf(328, 329, 330, 331), listOf("地下室", "地下廊下", "倉庫", "仓库", "使用人"), 0.50f, 0.84f),
            MapPinSpec("si_bath", "大浴场/更衣", listOf(332, 333), listOf("大浴場", "大浴场", "脱衣所", "更衣"), 0.76f, 0.82f),
            MapPinSpec("si_sakuya", "咲夜/女仆", listOf(320, 321, 322, 323), listOf("咲夜", "メイド", "女仆", "空き部屋"), 0.30f, 0.27f),
            MapPinSpec("si_balcony", "二楼走廊/阳台", listOf(319, 324, 327), listOf("二階廊下", "二楼走廊", "バルコニー", "阳台"), 0.50f, 0.24f),
            MapPinSpec("si_remilia", "蕾米莉亚私室", listOf(326), listOf("レミリア", "蕾米莉亚"), 0.72f, 0.28f),
        ),
    )

    val SUB_EIENTEI_INTERIOR = IllustratedMapDef(
        id = "sub_eientei_interior",
        title = "永远亭 · 内部",
        assetPath = "maps/map_sub_eientei_interior.jpg",
        headingKeywords = listOf("永远亭内部", "永遠亭内部", "永远亭·内部", "永远亭奥之院", "永遠亭奥ノ院", "永远亭", "永遠亭"),
        roomIdRange = 401..430,
        pins = listOf(
            MapPinSpec("ei_entrance", "入口/待合室", listOf(401, 403, 406), listOf("永遠亭入口", "永远亭入口", "待合室", "来客"), 0.48f, 0.72f),
            MapPinSpec("ei_clinic", "诊察室/调剂室", listOf(404, 405), listOf("診察室", "诊察室", "調剤室", "调剂室"), 0.26f, 0.50f),
            MapPinSpec("ei_cellar", "地下室/仓库", listOf(424, 427, 430), listOf("地下室", "倉庫", "仓库", "物置"), 0.25f, 0.74f),
            MapPinSpec("ei_hall", "走廊/庭院", listOf(407, 408, 409, 415, 421, 422), listOf("廊下", "縁側", "広間", "大厅", "庭"), 0.49f, 0.49f),
            MapPinSpec("ei_living", "居间/厨房", listOf(416, 417, 418), listOf("居間", "居间", "台所", "厨房", "厠"), 0.70f, 0.65f),
            MapPinSpec("ei_bath", "浴室/更衣", listOf(419, 420), listOf("脱衣所", "風呂", "浴室"), 0.80f, 0.52f),
            MapPinSpec("ei_rabbits", "铃仙/帝私室", listOf(410, 411, 412), listOf("鈴仙", "铃仙", "てゐ", "帝", "空き部屋"), 0.34f, 0.28f),
            MapPinSpec("ei_eirin", "永琳私室/二楼", listOf(413, 426, 428), listOf("永琳", "二階廊下", "二楼走廊"), 0.52f, 0.26f),
            MapPinSpec("ei_kaguya", "辉夜私室", listOf(414), listOf("輝夜", "辉夜"), 0.69f, 0.28f),
        ),
    )

    val SUB_MUGENKAN_INTERIOR = IllustratedMapDef(
        id = "sub_mugenkan_interior",
        title = "梦幻馆 · 馆内",
        assetPath = "maps/map_sub_mugenkan_interior.jpg",
        headingKeywords = listOf("梦幻馆", "夢幻館"),
        roomIdRange = 450..466,
        pins = listOf(
            MapPinSpec("mg_hall", "玄关/大厅", listOf(450, 465), listOf("玄関", "玄关", "ホール", "大厅"), 0.35f, 0.34f),
            MapPinSpec("mg_dining", "餐厅", listOf(453), listOf("ダイニング", "餐厅", "食堂"), 0.34f, 0.72f),
            MapPinSpec("mg_bath", "卫浴/仓库", listOf(454, 455, 456), listOf("バス", "浴室", "トイレ", "倉庫", "仓库"), 0.19f, 0.56f),
            MapPinSpec("mg_living", "客厅", listOf(461), listOf("リビング", "客厅", "起居室"), 0.52f, 0.52f),
            MapPinSpec("mg_corridor", "走廊", listOf(458), listOf("廊下", "走廊"), 0.54f, 0.31f),
            MapPinSpec("mg_kurumi", "胡桃/艾丽室", listOf(451, 452), listOf("くるみ", "胡桃", "エリー", "艾丽"), 0.51f, 0.16f),
            MapPinSpec("mg_twins", "梦月/幻月室", listOf(457, 459, 460), listOf("夢月", "梦月", "幻月", "空き部屋"), 0.63f, 0.21f),
            MapPinSpec("mg_yuuka", "幽香私室", listOf(463), listOf("幽香"), 0.67f, 0.34f),
            MapPinSpec("mg_terrace", "露台/阳台", listOf(462, 464), listOf("テラス", "露台", "バルコニー", "阳台"), 0.63f, 0.59f),
            MapPinSpec("mg_garden", "向日葵庭园", listOf(466), listOf("庭"), 0.80f, 0.62f),
        ),
    )

    val SUB_YAKUMO_MANOR = IllustratedMapDef(
        id = "sub_yakumo_manor",
        title = "八云邸 · 馆内",
        assetPath = "maps/map_sub_yakumo_manor.jpg",
        headingKeywords = listOf("八云邸", "八雲邸"),
        roomIdRange = 630..639,
        pins = listOf(
            MapPinSpec("yk_genkan", "八云邸玄关", listOf(630), listOf("八雲邸玄関", "八云邸玄关", "玄関", "玄关"), 0.36f, 0.72f),
            MapPinSpec("yk_corridor", "走廊", listOf(631), listOf("八雲邸廊下", "八云邸走廊", "廊下"), 0.44f, 0.44f),
            MapPinSpec("yk_garden", "中庭", listOf(632), listOf("八雲邸庭", "八云邸庭院", "庭"), 0.51f, 0.50f),
            MapPinSpec("yk_yukari", "紫私室", listOf(633), listOf("紫"), 0.19f, 0.44f),
            MapPinSpec("yk_empty", "空房间", listOf(634), listOf("空部屋", "空房"), 0.29f, 0.52f),
            MapPinSpec("yk_chen", "橙私室", listOf(635), listOf("橙"), 0.74f, 0.58f),
            MapPinSpec("yk_bath", "浴室", listOf(636), listOf("八雲邸風呂", "風呂", "浴室"), 0.87f, 0.50f),
            MapPinSpec("yk_kitchen", "厨房", listOf(637), listOf("八雲邸台所", "台所", "厨房"), 0.71f, 0.31f),
            MapPinSpec("yk_ran", "蓝私室", listOf(638), listOf("藍", "蓝"), 0.64f, 0.72f),
            MapPinSpec("yk_living", "居间", listOf(639), listOf("八雲邸居間", "居間", "居间"), 0.40f, 0.25f),
        ),
    )

    val SUB_CHIREIDEN_INTERIOR = IllustratedMapDef(
        id = "sub_chireiden_interior",
        title = "地灵殿 · 馆内",
        assetPath = "maps/map_sub_chireiden_interior.jpg",
        headingKeywords = listOf("地灵殿馆内", "地霊殿館内", "地灵殿内部", "地霊殿内部"),
        roomIdRange = 904..926,
        pins = listOf(
            MapPinSpec("cd_hall", "大广间", listOf(904), listOf("大広間", "大广间", "大厅"), 0.26f, 0.78f),
            MapPinSpec("cd_corridor1", "一楼走廊/卫", listOf(905, 906, 909, 910), listOf("一階廊下", "一楼走廊", "厨房", "食料庫"), 0.36f, 0.65f),
            MapPinSpec("cd_library", "书斋", listOf(920), listOf("書斎", "书斋"), 0.31f, 0.28f),
            MapPinSpec("cd_satori", "觉/恋私室", listOf(919, 918), listOf("さとり", "觉", "こいし", "恋"), 0.17f, 0.44f),
            MapPinSpec("cd_courtyard", "中庭", listOf(926), listOf("中庭"), 0.49f, 0.46f),
            MapPinSpec("cd_corridor2", "二楼走廊/阳台", listOf(914, 915, 916, 917), listOf("二階廊下", "二楼走廊", "バルコニー", "阳台", "物置"), 0.57f, 0.25f),
            MapPinSpec("cd_dining", "食堂/宠室", listOf(913, 911, 912), listOf("食堂", "お空", "阿空", "お燐", "阿燐"), 0.62f, 0.66f),
            MapPinSpec("cd_bath", "浴室/更衣", listOf(921, 922), listOf("風呂", "浴室", "脱衣所", "更衣"), 0.74f, 0.41f),
            MapPinSpec("cd_garden", "后院/玫瑰园", listOf(923, 925), listOf("裏庭", "后院", "バラ園", "玫瑰园"), 0.87f, 0.56f),
        ),
    )

    val SUB_WATATSUKI_INTERIOR = IllustratedMapDef(
        id = "sub_watatsuki_interior",
        title = "绵月亭 · 亭内",
        assetPath = "maps/map_sub_watatsuki_interior.jpg",
        headingKeywords = listOf("绵月亭", "綿月亭"),
        roomIdRange = 1020..1044,
        pins = listOf(
            MapPinSpec("wt_gate", "绵月亭门", listOf(1020, 1023), listOf("綿月亭・門", "绵月亭门", "門番"), 0.77f, 0.66f),
            MapPinSpec("wt_corridor1", "玄关/一楼回廊", listOf(1021, 1022, 1025, 1031), listOf("玄関", "玄关", "一階回廊", "一楼回廊", "宝物庫"), 0.66f, 0.52f),
            MapPinSpec("wt_dining", "玉兔食堂", listOf(1024, 1026), listOf("玉兎食堂", "玉兔食堂", "食堂"), 0.30f, 0.62f),
            MapPinSpec("wt_reisen", "铃仙/空室", listOf(1032, 1033), listOf("レイセン", "铃仙", "空き部屋"), 0.18f, 0.46f),
            MapPinSpec("wt_courtyard", "中庭/四阿", listOf(1035, 1036), listOf("中庭", "四阿"), 0.46f, 0.45f),
            MapPinSpec("wt_corridor2", "二楼回廊", listOf(1040), listOf("二階回廊", "二楼回廊"), 0.31f, 0.31f),
            MapPinSpec("wt_kitchen", "厨房/食料库", listOf(1027, 1028), listOf("厨房", "食料庫"), 0.42f, 0.19f),
            MapPinSpec("wt_audience", "应接间/丰姬室", listOf(1044, 1041, 1043), listOf("応接間", "应接间", "豊姫", "丰姬", "書斎"), 0.65f, 0.26f),
            MapPinSpec("wt_yorihime", "依姬私室", listOf(1042), listOf("依姫", "依姬"), 0.83f, 0.41f),
            MapPinSpec("wt_bath", "浴室/更衣", listOf(1029, 1030), listOf("脱衣所", "風呂", "浴室"), 0.61f, 0.44f),
        ),
    )

    val UNDERWORLD = IllustratedMapDef(
        id = "underworld",
        title = "地底 · 旧地狱街道与地灵殿",
        assetPath = "maps/map_underworld.jpg",
        headingKeywords = listOf("地底", "地灵殿", "地霊殿", "旧地狱", "旧地獄", "灼热地狱", "灼熱地獄"),
        roomIdRange = 901..949,
        pins = listOf(
            MapPinSpec("uw_shaft", "纵穴之底", listOf(948, 947), listOf("縦穴", "纵穴", "ちやり"), 0.14f, 0.45f),
            MapPinSpec("uw_bridge", "桥/川岸/住宅", listOf(940, 941, 942, 943, 944, 945, 946), listOf("橋", "桥", "川岸", "パルスィ", "帕露西", "ヤマメ", "琪斯美", "キスメ"), 0.47f, 0.77f),
            MapPinSpec("uw_street", "旧地狱街道/酒场", listOf(931, 932, 933, 935, 936, 937, 938, 939), listOf("大通り", "裏通り", "酒場", "酒场", "勇儀", "鬼の溜まり場", "路地裏"), 0.66f, 0.57f),
            MapPinSpec("uw_onsen", "地底温泉", listOf(934), listOf("温泉"), 0.85f, 0.66f),
            MapPinSpec("uw_palace", "地灵殿", listOf(901, 904, 905, 906, 909, 910, 911, 912, 913, 914, 915, 916, 917, 918, 919, 920, 921, 922, 923, 925, 926), listOf("地霊殿", "地灵殿", "大広間", "さとり", "こいし", "お燐", "お空", "バラ園", "玫瑰园"), 0.41f, 0.28f),
            MapPinSpec("uw_hell", "灼热地狱迹", listOf(928, 929, 930, 949), listOf("灼熱地獄", "灼热地狱", "人工太陽", "人工太阳", "血の池", "托卡马克"), 0.79f, 0.28f),
        ),
    )

    val LUNAR_CAPITAL = IllustratedMapDef(
        id = "lunar_capital",
        title = "梦之世界 · 月之都与绵月亭",
        assetPath = "maps/map_lunar_capital.jpg",
        headingKeywords = listOf("月之都", "月の都", "月都", "绵月亭", "綿月亭", "梦之世界", "夢の世界", "静寂海", "静かの海"),
        roomIdRange = 1001..1072,
        pins = listOf(
            MapPinSpec("lc_dream", "梦之世界/哆来咪", listOf(1050, 1051, 1052, 1053, 1054, 1055), listOf("ドレミー", "哆来咪", "梦之世界", "夢の世界"), 0.14f, 0.65f),
            MapPinSpec("lc_junko", "静寂海/纯狐邸", listOf(1060, 1061, 1062, 1063, 1064, 1065, 1066, 1067, 1068, 1070, 1071, 1072), listOf("純狐", "纯狐", "ヘカーティア", "クラウンピース", "静寂海"), 0.25f, 0.30f),
            MapPinSpec("lc_gate", "槐安通路/入口", listOf(1001, 1015, 1016), listOf("槐安通路", "砂浜", "入り江"), 0.47f, 0.77f),
            MapPinSpec("lc_capital", "月之都/玉兔街", listOf(1002, 1003, 1004, 1005, 1006, 1007, 1008, 1009, 1010, 1011, 1012, 1013, 1014), listOf("月の都", "月之都", "玉兎街", "広場", "桃林", "サグメ", "鈴瑚", "清蘭"), 0.56f, 0.47f),
            MapPinSpec("lc_watatsuki", "绵月亭", listOf(1020, 1021, 1022, 1023, 1024, 1025, 1026, 1027, 1028, 1029, 1030, 1031, 1032, 1033, 1035, 1036, 1040, 1041, 1042, 1043, 1044), listOf("綿月亭", "绵月亭", "豊姫", "依姫", "レイセン"), 0.72f, 0.22f),
        ),
    )

    val MAKAI = IllustratedMapDef(
        id = "makai",
        title = "魔界 · 万魔殿与魔界都市",
        assetPath = "maps/map_makai.jpg",
        headingKeywords = listOf("魔界", "万魔殿", "黄昏街", "法界", "冰雪世界"),
        roomIdRange = 1101..1159,
        pins = listOf(
            MapPinSpec("mk_portal", "传送点", listOf(1101), listOf("传送点"), 0.50f, 0.83f),
            MapPinSpec("mk_sara", "萨拉小屋", listOf(1102, 1103), listOf("萨拉"), 0.25f, 0.76f),
            MapPinSpec("mk_street", "黄昏街/商贸城", listOf(1105, 1106, 1108, 1110), listOf("黄昏街", "商贸城", "环形路", "流光巷"), 0.50f, 0.56f),
            MapPinSpec("mk_pandemonium", "万魔殿", listOf(1104), listOf("万魔殿"), 0.50f, 0.24f),
            MapPinSpec("mk_starlight", "星辰之家", listOf(1107, 1111, 1116, 1117, 1118, 1119, 1120, 1121, 1122, 1123, 1124, 1125, 1126, 1127, 1128, 1129), listOf("星辰之家", "公寓"), 0.18f, 0.51f),
            MapPinSpec("mk_villa", "别墅区/写字楼", listOf(1109, 1112, 1113, 1114, 1115, 1130, 1131, 1132, 1133, 1134, 1135), listOf("别墅区", "写字楼"), 0.82f, 0.62f),
            MapPinSpec("mk_ice", "冰雪世界", listOf(1140, 1141, 1142, 1143, 1144, 1145, 1146, 1147, 1148, 1149), listOf("冰雪世界"), 0.18f, 0.22f),
            MapPinSpec("mk_hokkai", "法界", listOf(1150, 1151, 1152, 1153, 1154, 1155, 1156, 1157, 1158, 1159), listOf("法界"), 0.80f, 0.22f),
        ),
    )

    val SUB_MAUSOLEUM_INTERIOR = IllustratedMapDef(
        id = "sub_mausoleum_interior",
        title = "神灵庙 · 道场与神子居所",
        assetPath = "maps/map_sub_mausoleum_interior.jpg",
        headingKeywords = listOf("神灵庙", "神霊廟", "灵庙", "霊廟", "仙界"),
        roomIdRange = 123..135,
        pins = listOf(
            MapPinSpec("ms_gate", "灵庙大门", listOf(123), listOf("霊廟大門", "灵庙大门", "大門", "大门"), 0.21f, 0.72f),
            MapPinSpec("ms_plaza", "灵庙广场", listOf(124), listOf("霊廟広場", "灵庙广场", "広場", "广场"), 0.42f, 0.74f),
            MapPinSpec("ms_dojo", "道场", listOf(126), listOf("道場", "道场"), 0.25f, 0.50f),
            MapPinSpec("ms_store", "宝库/藏", listOf(134), listOf("蔵", "宝库", "藏"), 0.27f, 0.25f),
            MapPinSpec("ms_garden", "枯山水", listOf(131), listOf("枯山水"), 0.55f, 0.54f),
            MapPinSpec("ms_corridor", "回廊", listOf(130, 135), listOf("廊下", "回廊", "走廊"), 0.55f, 0.36f),
            MapPinSpec("ms_tojiko", "屠自古私室", listOf(125), listOf("屠自古"), 0.46f, 0.24f),
            MapPinSpec("ms_miko", "神子私室", listOf(128), listOf("神子"), 0.60f, 0.24f),
            MapPinSpec("ms_futo", "布都私室", listOf(127), listOf("布都"), 0.73f, 0.25f),
            MapPinSpec("ms_bath", "汤殿", listOf(133), listOf("湯殿", "汤殿", "風呂", "浴室"), 0.87f, 0.30f),
            MapPinSpec("ms_alchemy", "调药室", listOf(132), listOf("調薬室", "调药室"), 0.83f, 0.48f),
            MapPinSpec("ms_guest", "客间", listOf(129), listOf("客間", "客间"), 0.78f, 0.68f),
        ),
    )

    val SUB_MARISA_SHOP = IllustratedMapDef(
        id = "sub_marisa_shop",
        title = "雾雨魔法店 · 魔理沙宅",
        assetPath = "maps/map_sub_marisa_shop.jpg",
        headingKeywords = listOf("雾雨魔法店", "霧雨魔法店", "魔理沙宅", "魔理沙の家", "魔理沙家"),
        roomIdRange = 510..515,
        pins = listOf(
            MapPinSpec("mr_shop", "雾雨魔法店", listOf(510), listOf("霧雨魔法店", "雾雨魔法店"), 0.27f, 0.58f),
            MapPinSpec("mr_living", "居间", listOf(511), listOf("居間", "居间", "客厅"), 0.50f, 0.62f),
            MapPinSpec("mr_lab", "研究部屋", listOf(513), listOf("研究部屋", "研究室", "研究"), 0.74f, 0.59f),
            MapPinSpec("mr_bath", "浴室", listOf(514), listOf("風呂", "浴室"), 0.27f, 0.34f),
            MapPinSpec("mr_storage", "仓库", listOf(515), listOf("倉庫", "仓库"), 0.45f, 0.29f),
            MapPinSpec("mr_bedroom", "寝室", listOf(512), listOf("寝室", "卧室"), 0.68f, 0.30f),
        ),
    )

    val SUB_MINISTRY_HIGAN = IllustratedMapDef(
        id = "sub_ministry_higan",
        title = "是非曲直厅 · 法庭与官邸",
        assetPath = "maps/map_sub_ministry_higan.jpg",
        headingKeywords = listOf("是非曲直厅", "是非曲直庁", "是非曲直"),
        roomIdRange = 610..618,
        pins = listOf(
            MapPinSpec("mh_hall", "正厅", listOf(610), listOf("ホール", "正厅", "大厅"), 0.50f, 0.68f),
            MapPinSpec("mh_court", "法庭", listOf(612), listOf("法廷", "法庭"), 0.50f, 0.38f),
            MapPinSpec("mh_corridor", "回廊", listOf(613), listOf("廊下", "回廊", "走廊"), 0.29f, 0.50f),
            MapPinSpec("mh_lounge", "休息厅", listOf(614), listOf("ラウンジ", "休息厅", "休息室"), 0.17f, 0.66f),
            MapPinSpec("mh_empty", "档案/空室", listOf(618), listOf("空き部屋", "空房", "空室", "档案"), 0.17f, 0.45f),
            MapPinSpec("mh_bath", "浴室", listOf(617), listOf("風呂", "浴室"), 0.18f, 0.30f),
            MapPinSpec("mh_eiki", "映姬私室", listOf(615), listOf("映姫", "映姬"), 0.83f, 0.40f),
            MapPinSpec("mh_komachi", "小町私室", listOf(616), listOf("小町"), 0.85f, 0.65f),
        ),
    )

    val SUB_ANIMAL_REALM = IllustratedMapDef(
        id = "sub_animal_realm",
        title = "畜生界 · 灵长园与三大家宅",
        assetPath = "maps/map_sub_animal_realm.jpg",
        headingKeywords = listOf("畜生界", "畜生大都会", "畜生メトロポリス", "灵长园", "霊長園"),
        roomIdRange = 640..655,
        pins = listOf(
            MapPinSpec("ar_gate", "异界关所", listOf(640), listOf("異界の関所", "异界关所", "関所", "关所"), 0.48f, 0.80f),
            MapPinSpec("ar_metro", "畜生大都会", listOf(641), listOf("畜生メトロポリス", "畜生大都会", "メトロポリス"), 0.48f, 0.50f),
            MapPinSpec("ar_garden", "灵长园", listOf(642), listOf("霊長園", "灵长园"), 0.46f, 0.25f),
            MapPinSpec("ar_keiki", "袿姬/磨弓室", listOf(644, 645), listOf("袿姫", "袿姬", "磨弓"), 0.36f, 0.22f),
            MapPinSpec("ar_bath", "灵长园浴室", listOf(643), listOf("霊長園の風呂", "灵长园浴室", "風呂", "浴室"), 0.60f, 0.23f),
            MapPinSpec("ar_yachie", "八千慧宅", listOf(647, 648, 646), listOf("八千慧"), 0.21f, 0.51f),
            MapPinSpec("ar_saki", "早鬼宅", listOf(650, 651, 652), listOf("早鬼"), 0.79f, 0.36f),
            MapPinSpec("ar_yuuma", "尤魔宅", listOf(653, 654, 655), listOf("尤魔"), 0.76f, 0.64f),
        ),
    )

    val SUB_KASEN_MANOR = IllustratedMapDef(
        id = "sub_kasen_manor",
        title = "仙人屋敷 · 华扇宅邸",
        assetPath = "maps/map_sub_kasen_manor.jpg",
        headingKeywords = listOf("仙人屋敷", "仙人の屋敷", "仙人宅邸", "华扇宅", "華扇宅"),
        roomIdRange = 720..730,
        pins = listOf(
            MapPinSpec("km_genkan", "玄关/山门", listOf(729), listOf("玄関", "玄关"), 0.37f, 0.72f),
            MapPinSpec("km_garden", "庭院", listOf(730), listOf("庭"), 0.55f, 0.62f),
            MapPinSpec("km_dojo", "道场", listOf(722), listOf("道場", "道场"), 0.22f, 0.51f),
            MapPinSpec("km_living", "居间", listOf(726), listOf("居間", "居间"), 0.41f, 0.37f),
            MapPinSpec("km_study", "书斋", listOf(724), listOf("書斎", "书斋"), 0.55f, 0.36f),
            MapPinSpec("km_kasen", "华扇私室", listOf(727, 725), listOf("華扇", "华扇", "大鷲", "大鹫"), 0.38f, 0.20f),
            MapPinSpec("km_guest", "二楼客间/空室", listOf(723, 728), listOf("二階客間", "二楼客间", "客間", "空き部屋", "空房"), 0.59f, 0.19f),
            MapPinSpec("km_kitchen", "厨房", listOf(720), listOf("台所", "厨房"), 0.72f, 0.39f),
            MapPinSpec("km_bath", "汤殿/浴室", listOf(721), listOf("風呂", "浴室", "汤殿"), 0.85f, 0.47f),
        ),
    )

    val SUB_SANCTUARY_MT_FOOT = IllustratedMapDef(
        id = "sub_sanctuary_mt_foot",
        title = "妖怪之山 · 圣域与浅间净秽山",
        assetPath = "maps/map_sub_sanctuary_mt_foot.jpg",
        headingKeywords = listOf("圣域", "聖域", "浅间净秽山", "浅間浄穢山", "磐永神社", "化石丛林"),
        roomIdRange = 736..762,
        pins = listOf(
            MapPinSpec("sf_entry", "圣域入口", listOf(736, 737), listOf("圣域入口", "招き猫", "招财猫"), 0.19f, 0.77f),
            MapPinSpec("sf_huts", "山童/美天小屋", listOf(740, 742, 744, 746, 748, 750), listOf("山童", "美天", "合欢", "姥芽", "魑魅", "驯子"), 0.26f, 0.52f),
            MapPinSpec("sf_cliff", "秘天崖/深奥", listOf(738, 739, 741, 743), listOf("森の深奥", "深奥", "秘天崖", "猿猴通路", "深林道"), 0.22f, 0.21f),
            MapPinSpec("sf_stream", "圣域深道/密道", listOf(747, 749, 757), listOf("圣域深道", "山中密道", "巧克力河"), 0.48f, 0.56f),
            MapPinSpec("sf_tunnel", "月都秘道/竖穴", listOf(745, 752, 756), listOf("月都秘道", "四季竖穴", "月海通路"), 0.73f, 0.62f),
            MapPinSpec("sf_fossil", "化石丛林荒地", listOf(755, 758), listOf("化石丛林", "化石深道", "荒地"), 0.84f, 0.74f),
            MapPinSpec("sf_shrine", "磐永神社/净秽山", listOf(751, 753, 754, 759, 760, 762), listOf("浅间净秽山", "浅间", "磐永神社", "本殿", "内屋"), 0.66f, 0.23f),
            MapPinSpec("sf_onsen", "圣域温泉", listOf(761), listOf("浴室", "温泉"), 0.84f, 0.34f),
        ),
    )

    val SUB_HEAVEN_HINANAWI = IllustratedMapDef(
        id = "sub_heaven_hinanawi",
        title = "天界 · 比那名居邸与有顶天",
        assetPath = "maps/map_sub_heaven_hinanawi.jpg",
        headingKeywords = listOf("比那名居邸", "比那名居", "有顶天", "有頂天", "天界", "玄云海", "玄雲海"),
        roomIdRange = 830..842,
        pins = listOf(
            MapPinSpec("hh_peach", "桃园/玄云海", listOf(833, 830), listOf("桃園", "桃园", "玄雲海", "玄云海"), 0.20f, 0.66f),
            MapPinSpec("hh_front", "比那名居邸前/街", listOf(831, 832, 834), listOf("比那名居邸前", "有頂天街", "有顶天街", "土間", "土间"), 0.48f, 0.74f),
            MapPinSpec("hh_hall", "应接间/居间", listOf(835, 838), listOf("応接間", "应接间", "居間", "居间"), 0.49f, 0.48f),
            MapPinSpec("hh_kitchen", "厨房/物置", listOf(836, 842), listOf("厨房", "物置"), 0.21f, 0.40f),
            MapPinSpec("hh_bath", "浴室", listOf(837), listOf("風呂", "浴室"), 0.28f, 0.25f),
            MapPinSpec("hh_tenshi", "天子私室", listOf(840), listOf("天子"), 0.48f, 0.22f),
            MapPinSpec("hh_iku", "衣玖私室", listOf(841), listOf("衣玖"), 0.68f, 0.25f),
            MapPinSpec("hh_washitsu", "和室", listOf(839), listOf("和室"), 0.73f, 0.52f),
        ),
    )

    val SUB_RAINBOW_DRAGON_CAVE = IllustratedMapDef(
        id = "sub_rainbow_dragon_cave",
        title = "虹龙洞 · 矿洞与龙宅",
        assetPath = "maps/map_sub_rainbow_dragon_cave.jpg",
        headingKeywords = listOf("虹龙洞", "虹龍洞", "龙宅", "龍宅"),
        roomIdRange = 851..874,
        pins = listOf(
            MapPinSpec("rd_cave", "虹龙洞/百百世", listOf(855, 856), listOf("虹龍洞", "虹龙洞", "百々世", "百百世"), 0.14f, 0.30f),
            MapPinSpec("rd_huts", "山坡三小屋", listOf(851, 852, 853), listOf("久侘歌", "駒草", "驹草", "魅須丸", "魅须丸"), 0.17f, 0.51f),
            MapPinSpec("rd_front", "龙宅前院", listOf(854), listOf("龙宅前院", "前院"), 0.45f, 0.77f),
            MapPinSpec("rd_bath", "浴室/厕所", listOf(866, 864, 870), listOf("浴室", "卫浴", "厕所"), 0.32f, 0.59f),
            MapPinSpec("rd_kitchen", "厨房", listOf(863), listOf("厨房"), 0.38f, 0.43f),
            MapPinSpec("rd_living", "龙宅客厅/走廊", listOf(861, 860), listOf("龙宅客厅", "一楼走廊", "客厅"), 0.56f, 0.50f),
            MapPinSpec("rd_dining", "餐厅", listOf(862), listOf("餐厅"), 0.75f, 0.52f),
            MapPinSpec("rd_workshop", "工作间", listOf(871), listOf("工作间"), 0.74f, 0.72f),
            MapPinSpec("rd_megumu", "龙的卧室/客卧", listOf(873, 865, 869), listOf("龙的卧室", "客卧"), 0.45f, 0.24f),
            MapPinSpec("rd_backyard", "后院/二楼走廊", listOf(867, 868), listOf("后院", "二楼走廊"), 0.62f, 0.25f),
            MapPinSpec("rd_tsukasa", "典的卧室", listOf(872), listOf("典的卧室", "典"), 0.74f, 0.30f),
            MapPinSpec("rd_terrace", "大露台", listOf(874), listOf("大露台", "露台"), 0.86f, 0.39f),
        ),
    )

    val SUB_JUNKO_DOREMY = IllustratedMapDef(
        id = "sub_junko_doremy",
        title = "静寂海 · 纯狐邸与哆来咪宅",
        assetPath = "maps/map_sub_junko_doremy.jpg",
        headingKeywords = listOf("静寂海", "静かの海", "纯狐邸", "純狐邸", "哆来咪宅", "ドレミー宅"),
        roomIdRange = 1050..1072,
        pins = listOf(
            MapPinSpec("jd_doremy_living", "哆来咪居间", listOf(1050), listOf("ドレミー宅・居間", "居間", "居间"), 0.18f, 0.61f),
            MapPinSpec("jd_doremy_bed", "哆来咪寝室", listOf(1051), listOf("ドレミー宅・寝室", "寝室"), 0.19f, 0.38f),
            MapPinSpec("jd_doremy_bath", "哆来咪卫浴/仓", listOf(1052, 1053, 1054, 1055), listOf("倉庫", "洗面所", "風呂", "トイレ", "浴室", "仓库"), 0.30f, 0.53f),
            MapPinSpec("jd_gate", "纯狐邸玄关", listOf(1060), listOf("純狐邸・玄関", "纯狐邸玄关", "玄関", "玄关"), 0.70f, 0.72f),
            MapPinSpec("jd_courtyard", "中庭", listOf(1068), listOf("中庭"), 0.65f, 0.52f),
            MapPinSpec("jd_kitchen", "厨房/浴室", listOf(1062, 1066, 1067, 1065), listOf("台所", "厨房", "脱衣所", "風呂", "物置"), 0.43f, 0.35f),
            MapPinSpec("jd_living", "居间/空室", listOf(1061, 1063, 1064), listOf("純狐邸・空き部屋", "クラウンピース", "克劳恩皮丝", "居間", "居间"), 0.60f, 0.35f),
            MapPinSpec("jd_roof", "观星屋上", listOf(1070), listOf("屋上", "屋顶", "露台"), 0.61f, 0.16f),
            MapPinSpec("jd_junko", "纯狐私室", listOf(1071), listOf("純狐私室", "纯狐私室", "純狐", "纯狐"), 0.82f, 0.27f),
            MapPinSpec("jd_hecatia", "赫卡提亚私室", listOf(1072), listOf("ヘカーティア", "赫卡提亚"), 0.86f, 0.48f),
        ),
    )

    val ALL_MAPS: List<IllustratedMapDef> = listOf(
        GENSOKYO_WORLD,
        SUB_THREE_FAIRIES,
        SUB_DREAM_RUINS,
        SUB_GRAND_VILLA,
        HAKUREI_SURROUNDINGS,
        HAKUREI_SHRINE,
        SUB_MAUSOLEUM_INTERIOR,
        MYOUREN_TEMPLE,
        HUMAN_VILLAGE,
        SUB_SCARLET_INTERIOR,
        SCARLET_MANSION,
        SUB_EIENTEI_INTERIOR,
        SUB_MUGENKAN_INTERIOR,
        BAMBOO_FOREST,
        SUB_MARISA_SHOP,
        SUB_DOLL_HOUSE,
        MAGIC_FOREST,
        SUB_MINISTRY_HIGAN,
        SUB_ANIMAL_REALM,
        SUB_HAKUGYOKUROU,
        SUB_YAKUMO_MANOR,
        NETHERWORLD,
        SUB_KASEN_MANOR,
        SUB_SANCTUARY_MT_FOOT,
        YOUKAI_MOUNTAIN_FOOT,
        SUB_HEAVEN_HINANAWI,
        SUB_RAINBOW_DRAGON_CAVE,
        YOUKAI_MOUNTAIN_SUMMIT,
        SUB_CHIREIDEN_INTERIOR,
        UNDERWORLD,
        SUB_WATATSUKI_INTERIOR,
        SUB_JUNKO_DOREMY,
        LUNAR_CAPITAL,
        MAKAI,
    )

    private val HAKUREI_SHRINE_ROOM_IDS = (1..21).toSet() + (52..56).toSet()
    private val HAKUREI_OUTER_ROOM_IDS = (22..51).toSet() + (57..70).toSet()
    private val MYOUREN_OUTER_ROOM_IDS = (101..122).toSet() + (136..140).toSet()
    private val SCARLET_OUTER_ROOM_IDS = setOf(301, 302, 303, 304, 305, 306, 307, 308, 340, 341, 342, 343, 344, 345, 346, 347, 348, 349)
    private val BAMBOO_OUTER_ROOM_IDS = (431..447).toSet()
    private val MAGIC_OUTER_ROOM_IDS = (501..509).toSet() + (534..541).toSet()
    private val NETHERWORLD_OUTER_ROOM_IDS = (601..609).toSet()
    private val FOOT_OUTER_ROOM_IDS = (701..719).toSet() + (731..735).toSet()
    private val SUMMIT_OUTER_ROOM_IDS = (801..826).toSet()
    private val UNDERWORLD_OUTER_ROOM_IDS = setOf(901) + (928..949).toSet()
    private val LUNAR_OUTER_ROOM_IDS = (1001..1016).toSet()
    private val WORLD_OUTING_KEYWORDS = listOf(
        "博丽神社", "命莲寺", "人里", "人间之里", "红魔馆", "雾之湖",
        "迷途竹林", "魔法之森", "魔法森林", "冥界", "三途川", "妖怪之山",
        "地底", "月之都", "梦之世界", "魔界",
    )

    fun resolve(
        mapLines: List<ZoneLine>,
        mapOptions: List<ConsoleOption>,
        actionOptions: List<ConsoleOption>,
        currentLocationId: Int?,
        roomDirectory: List<VmRoomOccupancy>,
        recentStoryLines: List<ZoneLine> = emptyList(),
    ): ResolvedIllustratedMap? {
        val combinedOptions = LinkedHashMap<String, ConsoleOption>(mapOptions.size + actionOptions.size)
        for (opt in mapOptions) {
            combinedOptions.putIfAbsent(opt.submitValue, opt)
        }
        for (opt in actionOptions) {
            combinedOptions.putIfAbsent(opt.submitValue, opt)
        }
        val optionPool = combinedOptions.values.toList()
        // 切换地图页签时优先使用当前地图页专属按钮判断区域归属，防止旧的 actionOptions 劫持当前页面；
        // 同时排除常驻的 `当前位置→[xx]` 返回按钮，防止从外景切看室内页时被当前所在房间误判回外景总图。
        val pageScopeOptions = if (mapOptions.size >= 2) mapOptions else optionPool
        val pageIdentityOptions = pageScopeOptions.filterNot { opt ->
            opt.label.contains("当前位置") || opt.label.contains("現在位置")
        }.ifEmpty { pageScopeOptions }

        // 收集最新的地图行与剧情标题行，按 serial 降序扫描，保证切图后立即命中最新标题而非停留在旧页标题
        val candidateHeadingLines = (mapLines.takeLast(16) + recentStoryLines.takeLast(16))
            .distinctBy { it.serial }
            .sortedByDescending { it.serial }

        val hasOuterHakureiOption = isOuterOverviewPage(pageIdentityOptions, HAKUREI_OUTER_ROOM_IDS, HAKUREI_SHRINE_ROOM_IDS)
        val hasOuterMyourenOption = isOuterOverviewPage(pageIdentityOptions, MYOUREN_OUTER_ROOM_IDS, SUB_MAUSOLEUM_INTERIOR.roomIdRange.toSet())
        val hasOuterScarletOption = isOuterOverviewPage(pageIdentityOptions, SCARLET_OUTER_ROOM_IDS, SUB_SCARLET_INTERIOR.roomIdRange.toSet())
        val hasOuterBambooOption = isOuterOverviewPage(pageIdentityOptions, BAMBOO_OUTER_ROOM_IDS, SUB_EIENTEI_INTERIOR.roomIdRange.toSet())
        val hasOuterMagicOption = isOuterOverviewPage(
            pageIdentityOptions,
            MAGIC_OUTER_ROOM_IDS,
            SUB_DOLL_HOUSE.roomIdRange.toSet() + SUB_MARISA_SHOP.roomIdRange.toSet(),
        )
        val hasOuterNetherworldOption = isOuterOverviewPage(
            pageIdentityOptions,
            NETHERWORLD_OUTER_ROOM_IDS,
            (620..629).toSet() + SUB_YAKUMO_MANOR.roomIdRange.toSet() + SUB_MINISTRY_HIGAN.roomIdRange.toSet() + SUB_ANIMAL_REALM.roomIdRange.toSet(),
        )
        val hasOuterFootOption = isOuterOverviewPage(
            pageIdentityOptions,
            FOOT_OUTER_ROOM_IDS,
            SUB_KASEN_MANOR.roomIdRange.toSet() + SUB_SANCTUARY_MT_FOOT.roomIdRange.toSet(),
        )
        val hasOuterSummitOption = isOuterOverviewPage(
            pageIdentityOptions,
            SUMMIT_OUTER_ROOM_IDS,
            SUB_HEAVEN_HINANAWI.roomIdRange.toSet() + SUB_RAINBOW_DRAGON_CAVE.roomIdRange.toSet(),
        )
        val hasOuterUnderworldOption = isOuterOverviewPage(pageIdentityOptions, UNDERWORLD_OUTER_ROOM_IDS, SUB_CHIREIDEN_INTERIOR.roomIdRange.toSet())
        val hasOuterLunarOption = isOuterOverviewPage(
            pageIdentityOptions,
            LUNAR_OUTER_ROOM_IDS,
            SUB_WATATSUKI_INTERIOR.roomIdRange.toSet() + SUB_JUNKO_DOREMY.roomIdRange.toSet(),
        )
        val regionButtonHits = WORLD_OUTING_KEYWORDS.count { kw ->
            pageScopeOptions.any { opt ->
                val clean = TextZoneOptionRouter.normalizeOptionLabel(opt.label)
                clean.contains(kw) || opt.label.contains(kw)
            }
        }

        // 优先级 0：外出 / 幻想乡全景大地图（多区域按钮同屏）
        if (regionButtonHits >= 3) {
            return buildResolved(GENSOKYO_WORLD, optionPool, currentLocationId, roomDirectory)
        }

        // 优先级 1：按最新行顺序匹配标题显式命中的子区域名
        var headingMatch: IllustratedMapDef? = null
        for (line in candidateHeadingLines) {
            val text = line.plainText
            val hit = matchHeadingLine(
                text = text,
                hasOuterHakureiOption = hasOuterHakureiOption,
                hasOuterMyourenOption = hasOuterMyourenOption,
                hasOuterScarletOption = hasOuterScarletOption,
                hasOuterBambooOption = hasOuterBambooOption,
                hasOuterMagicOption = hasOuterMagicOption,
                hasOuterNetherworldOption = hasOuterNetherworldOption,
                hasOuterFootOption = hasOuterFootOption,
                hasOuterSummitOption = hasOuterSummitOption,
                hasOuterUnderworldOption = hasOuterUnderworldOption,
                hasOuterLunarOption = hasOuterLunarOption,
                currentLocationId = currentLocationId,
            )
            if (hit != null) {
                headingMatch = hit
                break
            }
        }
        if (headingMatch != null) {
            return buildResolved(headingMatch, optionPool, currentLocationId, roomDirectory)
        }

        // 优先级 2：房间 ID 命中重合度最高（优先用排除当前位置快捷按钮后的 pageIdentityOptions 计分，至少命中 >= 2 个地标）
        val bestFromPage = pickBestByRoomIds(
            options = pageIdentityOptions,
            hasOuterHakureiOption = hasOuterHakureiOption,
            hasOuterMyourenOption = hasOuterMyourenOption,
            hasOuterScarletOption = hasOuterScarletOption,
            hasOuterBambooOption = hasOuterBambooOption,
            hasOuterMagicOption = hasOuterMagicOption,
            hasOuterNetherworldOption = hasOuterNetherworldOption,
            hasOuterFootOption = hasOuterFootOption,
            hasOuterSummitOption = hasOuterSummitOption,
            hasOuterUnderworldOption = hasOuterUnderworldOption,
            hasOuterLunarOption = hasOuterLunarOption,
            currentLocationId = currentLocationId,
        )
        if (bestFromPage != null) {
            return buildResolved(bestFromPage, optionPool, currentLocationId, roomDirectory)
        }
        if (pageScopeOptions !== optionPool) {
            val bestFromAll = pickBestByRoomIds(
                options = optionPool,
                hasOuterHakureiOption = hasOuterHakureiOption,
                hasOuterMyourenOption = hasOuterMyourenOption,
                hasOuterScarletOption = hasOuterScarletOption,
                hasOuterBambooOption = hasOuterBambooOption,
                hasOuterMagicOption = hasOuterMagicOption,
                hasOuterNetherworldOption = hasOuterNetherworldOption,
                hasOuterFootOption = hasOuterFootOption,
                hasOuterSummitOption = hasOuterSummitOption,
                hasOuterUnderworldOption = hasOuterUnderworldOption,
                hasOuterLunarOption = hasOuterLunarOption,
                currentLocationId = currentLocationId,
            )
            if (bestFromAll != null) {
                return buildResolved(bestFromAll, optionPool, currentLocationId, roomDirectory)
            }
        }

        // 优先级 3：currentLocationId 落在区域 ID 段且至少命中 1 个可达地标
        if (currentLocationId != null && currentLocationId > 0) {
            val rangeCandidates = ALL_MAPS.filter { it.id != GENSOKYO_WORLD.id && currentLocationId in it.roomIdRange }
            for (candidate in rangeCandidates) {
                val chosen = when {
                    candidate.id == HAKUREI_SURROUNDINGS.id && !hasOuterHakureiOption && currentLocationId in HAKUREI_SHRINE_ROOM_IDS -> HAKUREI_SHRINE
                    candidate.id == HAKUREI_SURROUNDINGS.id && currentLocationId in SUB_GRAND_VILLA.roomIdRange -> SUB_GRAND_VILLA
                    candidate.id == MYOUREN_TEMPLE.id && !hasOuterMyourenOption && currentLocationId in SUB_MAUSOLEUM_INTERIOR.roomIdRange -> SUB_MAUSOLEUM_INTERIOR
                    candidate.id == SCARLET_MANSION.id && !hasOuterScarletOption && currentLocationId in SUB_SCARLET_INTERIOR.roomIdRange -> SUB_SCARLET_INTERIOR
                    candidate.id == BAMBOO_FOREST.id && currentLocationId in SUB_MUGENKAN_INTERIOR.roomIdRange -> SUB_MUGENKAN_INTERIOR
                    candidate.id == BAMBOO_FOREST.id && !hasOuterBambooOption && currentLocationId in SUB_EIENTEI_INTERIOR.roomIdRange -> SUB_EIENTEI_INTERIOR
                    candidate.id == MAGIC_FOREST.id && (!hasOuterMagicOption || currentLocationId in SUB_MARISA_SHOP.roomIdRange) && currentLocationId in SUB_MARISA_SHOP.roomIdRange -> SUB_MARISA_SHOP
                    candidate.id == MAGIC_FOREST.id && (!hasOuterMagicOption || currentLocationId in SUB_DOLL_HOUSE.roomIdRange) && currentLocationId in SUB_DOLL_HOUSE.roomIdRange -> SUB_DOLL_HOUSE
                    candidate.id == NETHERWORLD.id && !hasOuterNetherworldOption && currentLocationId in SUB_MINISTRY_HIGAN.roomIdRange -> SUB_MINISTRY_HIGAN
                    candidate.id == NETHERWORLD.id && !hasOuterNetherworldOption && currentLocationId in SUB_ANIMAL_REALM.roomIdRange -> SUB_ANIMAL_REALM
                    candidate.id == NETHERWORLD.id && currentLocationId in SUB_YAKUMO_MANOR.roomIdRange -> SUB_YAKUMO_MANOR
                    candidate.id == NETHERWORLD.id && !hasOuterNetherworldOption && currentLocationId in SUB_HAKUGYOKUROU.roomIdRange -> SUB_HAKUGYOKUROU
                    candidate.id == YOUKAI_MOUNTAIN_FOOT.id && !hasOuterFootOption && currentLocationId in SUB_KASEN_MANOR.roomIdRange -> SUB_KASEN_MANOR
                    candidate.id == YOUKAI_MOUNTAIN_FOOT.id && !hasOuterFootOption && currentLocationId in SUB_SANCTUARY_MT_FOOT.roomIdRange -> SUB_SANCTUARY_MT_FOOT
                    candidate.id == YOUKAI_MOUNTAIN_SUMMIT.id && !hasOuterSummitOption && currentLocationId in SUB_HEAVEN_HINANAWI.roomIdRange -> SUB_HEAVEN_HINANAWI
                    candidate.id == YOUKAI_MOUNTAIN_SUMMIT.id && !hasOuterSummitOption && currentLocationId in SUB_RAINBOW_DRAGON_CAVE.roomIdRange -> SUB_RAINBOW_DRAGON_CAVE
                    candidate.id == UNDERWORLD.id && !hasOuterUnderworldOption && currentLocationId in SUB_CHIREIDEN_INTERIOR.roomIdRange -> SUB_CHIREIDEN_INTERIOR
                    candidate.id == LUNAR_CAPITAL.id && !hasOuterLunarOption && currentLocationId in SUB_JUNKO_DOREMY.roomIdRange -> SUB_JUNKO_DOREMY
                    candidate.id == LUNAR_CAPITAL.id && !hasOuterLunarOption && currentLocationId in SUB_WATATSUKI_INTERIOR.roomIdRange -> SUB_WATATSUKI_INTERIOR
                    else -> candidate
                }
                val resolved = buildResolved(chosen, optionPool, currentLocationId, roomDirectory)
                if (resolved.matchedReachableCount >= 1) {
                    return resolved
                }
            }
        }

        return null
    }

    private fun matchHeadingLine(
        text: String,
        hasOuterHakureiOption: Boolean,
        hasOuterMyourenOption: Boolean,
        hasOuterScarletOption: Boolean,
        hasOuterBambooOption: Boolean,
        hasOuterMagicOption: Boolean,
        hasOuterNetherworldOption: Boolean,
        hasOuterFootOption: Boolean,
        hasOuterSummitOption: Boolean,
        hasOuterUnderworldOption: Boolean,
        hasOuterLunarOption: Boolean,
        currentLocationId: Int?,
    ): IllustratedMapDef? = when {
        text.contains("外出") || text.contains("幻想乡") || text.contains("幻想郷") -> GENSOKYO_WORLD
        SUB_THREE_FAIRIES.headingKeywords.any { text.contains(it) } -> SUB_THREE_FAIRIES
        SUB_DREAM_RUINS.headingKeywords.any { text.contains(it) } -> SUB_DREAM_RUINS
        SUB_GRAND_VILLA.headingKeywords.any { text.contains(it) } -> SUB_GRAND_VILLA
        HAKUREI_SURROUNDINGS.headingKeywords.any { text.contains(it) } -> HAKUREI_SURROUNDINGS
        SUB_MAUSOLEUM_INTERIOR.headingKeywords.any { text.contains(it) } ->
            if (hasOuterMyourenOption) MYOUREN_TEMPLE else SUB_MAUSOLEUM_INTERIOR
        MYOUREN_TEMPLE.headingKeywords.any { text.contains(it) } -> MYOUREN_TEMPLE
        HUMAN_VILLAGE.headingKeywords.any { text.contains(it) } -> HUMAN_VILLAGE
        SUB_SCARLET_INTERIOR.headingKeywords.any { text.contains(it) } -> SUB_SCARLET_INTERIOR
        SCARLET_MANSION.headingKeywords.any { text.contains(it) } ->
            if (!hasOuterScarletOption) SUB_SCARLET_INTERIOR else SCARLET_MANSION
        SUB_MUGENKAN_INTERIOR.headingKeywords.any { text.contains(it) } -> SUB_MUGENKAN_INTERIOR
        SUB_EIENTEI_INTERIOR.headingKeywords.any { text.contains(it) } ->
            if (hasOuterBambooOption) BAMBOO_FOREST else SUB_EIENTEI_INTERIOR
        BAMBOO_FOREST.headingKeywords.any { text.contains(it) } -> BAMBOO_FOREST
        SUB_MARISA_SHOP.headingKeywords.any { text.contains(it) } ->
            if (hasOuterMagicOption) MAGIC_FOREST else SUB_MARISA_SHOP
        SUB_DOLL_HOUSE.headingKeywords.any { text.contains(it) } -> SUB_DOLL_HOUSE
        MAGIC_FOREST.headingKeywords.any { text.contains(it) } ->
            when {
                !hasOuterMagicOption && currentLocationId in SUB_MARISA_SHOP.roomIdRange -> SUB_MARISA_SHOP
                !hasOuterMagicOption && currentLocationId in SUB_DOLL_HOUSE.roomIdRange -> SUB_DOLL_HOUSE
                else -> MAGIC_FOREST
            }
        SUB_MINISTRY_HIGAN.headingKeywords.any { text.contains(it) } ->
            if (hasOuterNetherworldOption) NETHERWORLD else SUB_MINISTRY_HIGAN
        SUB_ANIMAL_REALM.headingKeywords.any { text.contains(it) } ->
            if (hasOuterNetherworldOption) NETHERWORLD else SUB_ANIMAL_REALM
        SUB_YAKUMO_MANOR.headingKeywords.any { text.contains(it) } -> SUB_YAKUMO_MANOR
        SUB_HAKUGYOKUROU.headingKeywords.any { text.contains(it) } ->
            if (hasOuterNetherworldOption) NETHERWORLD else SUB_HAKUGYOKUROU
        NETHERWORLD.headingKeywords.any { text.contains(it) } -> NETHERWORLD
        SUB_KASEN_MANOR.headingKeywords.any { text.contains(it) } ->
            if (hasOuterFootOption) YOUKAI_MOUNTAIN_FOOT else SUB_KASEN_MANOR
        SUB_SANCTUARY_MT_FOOT.headingKeywords.any { text.contains(it) } ->
            if (hasOuterFootOption) YOUKAI_MOUNTAIN_FOOT else SUB_SANCTUARY_MT_FOOT
        YOUKAI_MOUNTAIN_FOOT.headingKeywords.any { text.contains(it) } -> YOUKAI_MOUNTAIN_FOOT
        SUB_HEAVEN_HINANAWI.headingKeywords.any { text.contains(it) } ->
            if (hasOuterSummitOption) YOUKAI_MOUNTAIN_SUMMIT else SUB_HEAVEN_HINANAWI
        SUB_RAINBOW_DRAGON_CAVE.headingKeywords.any { text.contains(it) } ->
            if (hasOuterSummitOption) YOUKAI_MOUNTAIN_SUMMIT else SUB_RAINBOW_DRAGON_CAVE
        YOUKAI_MOUNTAIN_SUMMIT.headingKeywords.any { text.contains(it) } -> YOUKAI_MOUNTAIN_SUMMIT
        SUB_CHIREIDEN_INTERIOR.headingKeywords.any { text.contains(it) } -> SUB_CHIREIDEN_INTERIOR
        UNDERWORLD.headingKeywords.any { text.contains(it) } ->
            if ((text.contains("地灵殿") || text.contains("地霊殿")) &&
                !text.contains("地底") && !text.contains("旧地狱") && !text.contains("旧地獄") &&
                !text.contains("灼热地狱") && !text.contains("灼熱地獄") &&
                !hasOuterUnderworldOption
            ) {
                SUB_CHIREIDEN_INTERIOR
            } else {
                UNDERWORLD
            }
        SUB_JUNKO_DOREMY.headingKeywords.any { text.contains(it) } ->
            if (hasOuterLunarOption) LUNAR_CAPITAL else SUB_JUNKO_DOREMY
        SUB_WATATSUKI_INTERIOR.headingKeywords.any { text.contains(it) } ->
            if (hasOuterLunarOption) LUNAR_CAPITAL else SUB_WATATSUKI_INTERIOR
        LUNAR_CAPITAL.headingKeywords.any { text.contains(it) } -> LUNAR_CAPITAL
        MAKAI.headingKeywords.any { text.contains(it) } -> MAKAI
        HAKUREI_SHRINE.headingKeywords.any { text.contains(it) } ->
            if (text.contains("前院") || text.contains("内部") || text.contains("后院") || text.contains("後院") ||
                text.contains("境内") || text.contains("本殿")
            ) {
                HAKUREI_SHRINE
            } else if (hasOuterHakureiOption) {
                HAKUREI_SURROUNDINGS
            } else {
                HAKUREI_SHRINE
            }
        else -> null
    }

    private fun isOuterOverviewPage(
        options: List<ConsoleOption>,
        outerIds: Set<Int>,
        innerIds: Set<Int>,
    ): Boolean {
        var outerHits = 0
        var innerHits = 0
        val seen = HashSet<Int>()
        for (opt in options) {
            val id = parseOptionRoomId(opt) ?: continue
            if (!seen.add(id)) continue
            if (id in outerIds) outerHits++
            if (id in innerIds) innerHits++
        }
        return outerHits >= 2 && (innerHits == 0 || outerHits >= innerHits)
    }

    private fun pickBestByRoomIds(
        options: List<ConsoleOption>,
        hasOuterHakureiOption: Boolean,
        hasOuterMyourenOption: Boolean,
        hasOuterScarletOption: Boolean,
        hasOuterBambooOption: Boolean,
        hasOuterMagicOption: Boolean,
        hasOuterNetherworldOption: Boolean,
        hasOuterFootOption: Boolean,
        hasOuterSummitOption: Boolean,
        hasOuterUnderworldOption: Boolean,
        hasOuterLunarOption: Boolean,
        currentLocationId: Int?,
    ): IllustratedMapDef? {
        var bestDef: IllustratedMapDef? = null
        var bestScore = 0
        for (def in ALL_MAPS) {
            if (def.id == GENSOKYO_WORLD.id) continue
            val score = countRoomIdMatches(def, options)
            val prefer = score > bestScore || (
                score == bestScore &&
                    score > 0 && (
                        (def.id == HAKUREI_SURROUNDINGS.id && bestDef?.id == HAKUREI_SHRINE.id && hasOuterHakureiOption) ||
                            (def.id == SUB_THREE_FAIRIES.id && bestDef?.id == HAKUREI_SURROUNDINGS.id && currentLocationId in SUB_THREE_FAIRIES.roomIdRange) ||
                            (def.id == SUB_DREAM_RUINS.id && bestDef?.id == HAKUREI_SURROUNDINGS.id && currentLocationId in SUB_DREAM_RUINS.roomIdRange) ||
                            (def.id == SUB_GRAND_VILLA.id && bestDef?.id == HAKUREI_SURROUNDINGS.id && currentLocationId in SUB_GRAND_VILLA.roomIdRange) ||
                            (def.id == SUB_MAUSOLEUM_INTERIOR.id && bestDef?.id == MYOUREN_TEMPLE.id && !hasOuterMyourenOption) ||
                            (def.id == SUB_SCARLET_INTERIOR.id && bestDef?.id == SCARLET_MANSION.id && !hasOuterScarletOption) ||
                            (def.id == SUB_MUGENKAN_INTERIOR.id && bestDef?.id == BAMBOO_FOREST.id && currentLocationId in SUB_MUGENKAN_INTERIOR.roomIdRange) ||
                            (def.id == SUB_EIENTEI_INTERIOR.id && bestDef?.id == BAMBOO_FOREST.id && !hasOuterBambooOption) ||
                            (def.id == SUB_MARISA_SHOP.id && bestDef?.id == MAGIC_FOREST.id && (!hasOuterMagicOption || currentLocationId in SUB_MARISA_SHOP.roomIdRange)) ||
                            (def.id == SUB_DOLL_HOUSE.id && bestDef?.id == MAGIC_FOREST.id && (!hasOuterMagicOption || currentLocationId in SUB_DOLL_HOUSE.roomIdRange)) ||
                            (def.id == SUB_MINISTRY_HIGAN.id && bestDef?.id == NETHERWORLD.id && !hasOuterNetherworldOption) ||
                            (def.id == SUB_ANIMAL_REALM.id && bestDef?.id == NETHERWORLD.id && !hasOuterNetherworldOption) ||
                            (def.id == SUB_YAKUMO_MANOR.id && (bestDef?.id == NETHERWORLD.id || bestDef?.id == SUB_HAKUGYOKUROU.id) && currentLocationId in SUB_YAKUMO_MANOR.roomIdRange) ||
                            (def.id == SUB_HAKUGYOKUROU.id && bestDef?.id == NETHERWORLD.id && !hasOuterNetherworldOption) ||
                            (def.id == SUB_KASEN_MANOR.id && bestDef?.id == YOUKAI_MOUNTAIN_FOOT.id && !hasOuterFootOption) ||
                            (def.id == SUB_SANCTUARY_MT_FOOT.id && bestDef?.id == YOUKAI_MOUNTAIN_FOOT.id && !hasOuterFootOption) ||
                            (def.id == SUB_HEAVEN_HINANAWI.id && bestDef?.id == YOUKAI_MOUNTAIN_SUMMIT.id && !hasOuterSummitOption) ||
                            (def.id == SUB_RAINBOW_DRAGON_CAVE.id && bestDef?.id == YOUKAI_MOUNTAIN_SUMMIT.id && !hasOuterSummitOption) ||
                            (def.id == SUB_CHIREIDEN_INTERIOR.id && bestDef?.id == UNDERWORLD.id && !hasOuterUnderworldOption) ||
                            (def.id == SUB_JUNKO_DOREMY.id && bestDef?.id == LUNAR_CAPITAL.id && !hasOuterLunarOption) ||
                            (def.id == SUB_WATATSUKI_INTERIOR.id && bestDef?.id == LUNAR_CAPITAL.id && !hasOuterLunarOption)
                        )
                )
            if (prefer) {
                bestScore = score
                bestDef = def
            }
        }
        return if (bestDef != null && bestScore >= 2) bestDef else null
    }

    private val CURRENT_LOCATION_PREFIX_REGEX = Regex("""^(?:当前位置|現在位置)\s*[→:：\-]*\s*(?:\[\d+]\s*)?""")

    /** 根据房间 ID 从实时分布、当前选项或全图目录反查可读房间名（去除裸编号与当前位置前缀）。 */
    fun resolveRoomName(
        roomId: Int,
        roomDirectory: List<VmRoomOccupancy>,
        allOptions: List<ConsoleOption>,
        preferredMap: IllustratedMapDef? = null,
    ): String? {
        roomDirectory.firstOrNull { it.locationId == roomId && it.roomName.isNotBlank() }?.let { return it.roomName }
        val optLabel = allOptions.firstOrNull { it.submitValue == roomId.toString() && it.label.isNotBlank() && it.label.trim() != roomId.toString() }
            ?.label
            ?.let { TextZoneOptionRouter.normalizeOptionLabel(it).ifBlank { it.trim() } }
        val isCurrentPrefix = optLabel != null && CURRENT_LOCATION_PREFIX_REGEX.containsMatchIn(optLabel)
        if (optLabel != null && !isCurrentPrefix) {
            return optLabel
        }
        if (preferredMap != null) {
            preferredMap.pins.firstOrNull { roomId in it.roomIds }?.let { return it.label }
        }
        for (def in ALL_MAPS) {
            if (def.id == GENSOKYO_WORLD.id) continue
            def.pins.firstOrNull { roomId in it.roomIds }?.let { return it.label }
        }
        return optLabel?.replace(CURRENT_LOCATION_PREFIX_REGEX, "")?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun buildResolved(
        def: IllustratedMapDef,
        options: List<ConsoleOption>,
        currentLocationId: Int?,
        roomDirectory: List<VmRoomOccupancy>,
    ): ResolvedIllustratedMap {
        var reachableCount = 0
        val resolvedPins = def.pins.map { pin ->
            val matchedOption = findOptionForPin(pin, options)
            if (matchedOption != null) reachableCount++
            val occupants = roomDirectory
                .filter { it.locationId in pin.roomIds }
                .flatMap { it.occupants }
                .distinctBy { it.charIndex }
            val isCurrent = (currentLocationId != null && currentLocationId in pin.roomIds) ||
                roomDirectory.any { it.isCurrentRoom && it.locationId in pin.roomIds }
            ResolvedMapPin(
                spec = pin,
                option = matchedOption,
                isCurrentRoom = isCurrent,
                occupants = occupants,
            )
        }
        return ResolvedIllustratedMap(
            def = def,
            pins = resolvedPins,
            matchedReachableCount = reachableCount,
        )
    }

    private fun countRoomIdMatches(def: IllustratedMapDef, options: List<ConsoleOption>): Int {
        var hits = 0
        for (pin in def.pins) {
            val idMatched = options.any { opt ->
                val optId = parseOptionRoomId(opt)
                optId != null && optId in pin.roomIds
            }
            if (idMatched) hits++
        }
        return hits
    }

    private fun findOptionForPin(pin: MapPinSpec, options: List<ConsoleOption>): ConsoleOption? {
        // 1. 精确提交值 / 编号匹配（按 pin.roomIds 优先序）
        for (rid in pin.roomIds) {
            val ridStr = rid.toString()
            options.firstOrNull { it.submitValue == ridStr || it.ordinal == rid }?.let { return it }
        }
        // 2. 归一化标签关键词匹配
        for (kw in pin.labelKeywords) {
            if (kw.isEmpty()) continue
            options.firstOrNull { opt ->
                val clean = TextZoneOptionRouter.normalizeOptionLabel(opt.label)
                clean.contains(kw, ignoreCase = true) || opt.label.contains(kw, ignoreCase = true)
            }?.let { return it }
        }
        return null
    }

    private fun parseOptionRoomId(option: ConsoleOption): Int? =
        option.submitValue.toIntOrNull() ?: option.ordinal
}

private val PIN_SHAPE = RoundedCornerShape(4.dp)

/**
 * 极简水墨插画交互式地图视口：
 * - 加载 16:9 手绘水墨底图，支持双指缩放拖拽及工具栏缩放倍率联动；
 * - 使用精确宽高比容器 + 自定义 Layout 定位可点击地标锚点，保证任意屏幕比例不偏移；
 * - 实时叠加当前位置暖金环与 VM 内存同地图人物分布徽标（零 emoji）。
 */
@Composable
internal fun IllustratedGameMapViewport(
    resolved: ResolvedIllustratedMap,
    zoomScale: Float,
    onZoomChange: (Float) -> Unit,
    onOption: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bitmap: ImageBitmap? = remember(resolved.def.assetPath) {
        runCatching {
            context.assets.open(resolved.def.assetPath).use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        }.getOrNull()
    }
    if (bitmap == null) return

    var panOffset by remember(resolved.def.id) { mutableStateOf(Offset.Zero) }
    val clampedZoom = zoomScale.coerceIn(0.85f, 2.4f)
    val aspect = (bitmap.width.toFloat() / bitmap.height.toFloat()).coerceIn(1.2f, 2.2f)

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(SglPalette.Backdrop)
            .pointerInput(resolved.def.id, clampedZoom) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextZoom = (clampedZoom * zoom).coerceIn(0.85f, 2.4f)
                    if (zoom != 1f) onZoomChange(nextZoom)
                    val maxPanX = (size.width * (nextZoom - 1f) * 0.5f).coerceAtLeast(0f)
                    val maxPanY = (size.height * (nextZoom - 1f) * 0.5f).coerceAtLeast(0f)
                    panOffset = if (nextZoom <= 1.01f) {
                        Offset.Zero
                    } else {
                        Offset(
                            x = (panOffset.x + pan.x).coerceIn(-maxPanX, maxPanX),
                            y = (panOffset.y + pan.y).coerceIn(-maxPanY, maxPanY),
                        )
                    }
                }
            },
    ) {
        val availW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val availH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val boxW: Float
        val boxH: Float
        if (availW / availH > aspect) {
            boxH = availH
            boxW = boxH * aspect
        } else {
            boxW = availW
            boxH = boxW / aspect
        }

        val density = androidx.compose.ui.platform.LocalDensity.current
        val boxWDp = with(density) { boxW.toDp() }
        val boxHDp = with(density) { boxH.toDp() }

        Box(
            modifier = Modifier
                .size(boxWDp, boxHDp)
                .graphicsLayer {
                    scaleX = clampedZoom
                    scaleY = clampedZoom
                    translationX = panOffset.x
                    translationY = panOffset.y
                },
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = resolved.def.title,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )

            // 过滤与活跃/当前/有人地标过近的暗态不可达标签（防小屏叠字），并按优先级排序保证当前位置置顶绘制
            val visiblePins = remember(resolved.pins) {
                val activePins = resolved.pins.filter { it.option != null || it.isCurrentRoom || it.occupants.isNotEmpty() }
                val filtered = resolved.pins.filter { pin ->
                    if (pin.option != null || pin.isCurrentRoom || pin.occupants.isNotEmpty()) {
                        true
                    } else {
                        activePins.none { active ->
                            val dx = active.spec.nx - pin.spec.nx
                            val dy = active.spec.ny - pin.spec.ny
                            (dx * dx + dy * dy) < (0.15f * 0.15f)
                        }
                    }
                }
                filtered.sortedBy { pin ->
                    when {
                        pin.isCurrentRoom -> 3
                        pin.option != null && pin.occupants.isNotEmpty() -> 2
                        pin.option != null || pin.occupants.isNotEmpty() -> 1
                        else -> 0
                    }
                }
            }

            // 精确定位所有地标锚点（中心对齐各自归一化坐标）
            Layout(
                modifier = Modifier.fillMaxSize(),
                content = {
                    visiblePins.forEach { pin ->
                        MapPinMarker(
                            pin = pin,
                            onOption = onOption,
                        )
                    }
                },
            ) { measurables, constraints ->
                val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeables.forEachIndexed { idx, placeable ->
                        val spec = visiblePins[idx].spec
                        val cx = (spec.nx * constraints.maxWidth).roundToInt()
                        val cy = (spec.ny * constraints.maxHeight).roundToInt()
                        val x = (cx - placeable.width / 2).coerceIn(0, (constraints.maxWidth - placeable.width).coerceAtLeast(0))
                        val y = (cy - placeable.height / 2).coerceIn(0, (constraints.maxHeight - placeable.height).coerceAtLeast(0))
                        placeable.placeRelative(IntOffset(x, y).x, IntOffset(x, y).y)
                    }
                }
            }
        }
    }
}

@Composable
private fun MapPinMarker(
    pin: ResolvedMapPin,
    onOption: (String) -> Unit,
) {
    val clickable = pin.option != null
    val hasOccupants = pin.occupants.isNotEmpty()
    val borderColor = when {
        pin.isCurrentRoom -> SglPalette.Gold
        hasOccupants -> SglPalette.GoldMuted
        clickable -> Color(0xFF4A4A56)
        else -> Color(0xFF282830)
    }
    val bgColor = when {
        pin.isCurrentRoom -> Color(0xEB221D15)
        clickable -> Color(0xDF0F0F12)
        else -> Color(0xA60F0F12)
    }
    val dotColor = when {
        pin.isCurrentRoom -> SglPalette.GoldBright
        hasOccupants -> SglPalette.Gold
        clickable -> SglPalette.Ink
        else -> SglPalette.InkMuted
    }
    val occupantSummary = remember(pin.occupants) {
        if (pin.occupants.isEmpty()) {
            null
        } else {
            val head = pin.occupants.take(3).joinToString("·") { occ ->
                if (occ.isSleeping) "${occ.callName}(眠)" else occ.callName
            }
            if (pin.occupants.size > 3) "$head 等${pin.occupants.size}人" else head
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .alpha(if (clickable || pin.isCurrentRoom || hasOccupants) 1f else 0.44f)
            .clip(PIN_SHAPE)
            .background(bgColor)
            .border(if (pin.isCurrentRoom) 1.dp else 0.65.dp, borderColor, PIN_SHAPE)
            .then(
                if (clickable) {
                    Modifier.clickable { onOption(pin.option!!.submitValue) }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 5.dp, vertical = 2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(if (pin.isCurrentRoom) 6.dp else 4.5.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = pin.spec.label,
                color = if (pin.isCurrentRoom) SglPalette.GoldBright else if (clickable) SglPalette.Ink else SglPalette.InkSecondary,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                fontWeight = if (pin.isCurrentRoom || clickable) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (pin.isCurrentRoom) {
                Text(
                    text = "当前",
                    color = SglPalette.Gold,
                    fontSize = 7.5.sp,
                    lineHeight = 9.sp,
                    maxLines = 1,
                )
            }
        }
        if (occupantSummary != null) {
            Text(
                text = occupantSummary,
                color = SglPalette.Gold,
                fontSize = 7.5.sp,
                lineHeight = 9.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 86.dp),
            )
        }
    }
}
