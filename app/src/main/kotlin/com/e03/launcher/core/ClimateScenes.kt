package com.e03.launcher.core

/**
 * 一键空调场景：车辆状态「场景」Tab 与设置「空调联动 → 开机场景」共用。
 * 写入经 [com.e03.launcher.core.live.VehicleBridge.apply]；未连车控时只改本地 [ClimateState]。
 */
object ClimateScenes {
    const val ID_NONE = ""
    const val ID_WINTER = "winter"
    const val ID_RAIN = "rain"
    const val ID_SUMMER = "summer"
    const val ID_CUSTOM = "custom"

    data class Scene(
        val id: String,
        val title: String,
        val desc: String,
        val steps: List<String>,
        val apply: (ClimateState) -> ClimateState,
    )

    val presets: List<Scene> = listOf(
        Scene(
            ID_WINTER, "冬季上车", "上车前快速暖舱",
            listOf("空调 26°C", "主驾座椅加热", "前风挡除霜"),
        ) { cl ->
            cl.copy(
                power = true, driverTemp = 26f, passengerTemp = 26f, sync = true,
                driverHeat = 3, driverVent = 0, defrostFront = true,
            )
        },
        Scene(
            ID_RAIN, "雨天除雾", "快速除霜，保持视野清晰",
            listOf("A/C 开启", "前风挡除霜", "后风挡除霜", "切到内循环"),
        ) { cl ->
            cl.copy(power = true, ac = true, defrostFront = true, defrostRear = true, recirc = true)
        },
        Scene(
            ID_SUMMER, "夏天降温", "暴晒后上车，快速降温",
            listOf("空调 16°C", "A/C 开启", "最大风量", "主驾座椅通风"),
        ) { cl ->
            cl.copy(
                power = true, driverTemp = 16f, passengerTemp = 16f, sync = true,
                ac = true, fan = ClimateState.FAN_MAX, fanAuto = false,
                driverVent = 3, driverHeat = 0,
            )
        },
    )

    fun byId(id: String): Scene? = presets.firstOrNull { it.id == id }

    fun customFromPrefs(prefs: Prefs): Scene {
        val temp = prefs.climateCustomTempC
        val fan = prefs.climateCustomFan
        val ac = prefs.climateCustomAc
        val defrost = prefs.climateCustomDefrost
        val recirc = prefs.climateCustomRecirc
        val heat = prefs.climateCustomSeatHeat
        val vent = prefs.climateCustomSeatVent
        val steps = buildList {
            add("空调 ${"%.1f".format(java.util.Locale.US, temp)}°C")
            if (ac) add("A/C 开启")
            add(if (fan >= ClimateState.FAN_MAX) "最大风量" else "风量 $fan 档")
            if (defrost) add("前风挡除霜")
            if (recirc) add("内循环")
            if (heat) add("主驾座椅加热")
            if (vent) add("主驾座椅通风")
        }
        return Scene(ID_CUSTOM, "自定义", "按设置里保存的预设写入", steps) { cl ->
            cl.copy(
                power = true,
                driverTemp = temp,
                passengerTemp = temp,
                sync = true,
                ac = ac,
                fan = fan.coerceIn(ClimateState.FAN_MIN, ClimateState.FAN_MAX),
                fanAuto = false,
                defrostFront = defrost,
                recirc = recirc,
                driverHeat = if (heat) 3 else 0,
                driverVent = if (vent) 3 else 0,
            )
        }
    }

    fun resolve(prefs: Prefs): Scene? = when (val id = prefs.climateBootSceneId) {
        ID_NONE -> null
        ID_CUSTOM -> customFromPrefs(prefs)
        else -> byId(id)
    }

    fun applyTo(state: DeskState, scene: Scene) {
        state.climate = scene.apply(state.climate)
    }

    val bootChipIds = listOf(ID_NONE, ID_WINTER, ID_RAIN, ID_SUMMER, ID_CUSTOM)
    val bootChipLabels = listOf("关闭", "冬季上车", "雨天除雾", "夏天降温", "自定义")
}
