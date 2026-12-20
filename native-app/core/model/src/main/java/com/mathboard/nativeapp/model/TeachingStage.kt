package com.mathboard.nativeapp.model

data class LessonCard(
    val title: String,
    val twoLineSummary: String,
    val prompt: String,
    val captureCanvas: Boolean = false
) {
    val summary = twoLineSummary.replace("\n", "")
}

private fun handwriting(summary: String, prompt: String) =
    LessonCard("解析画布手写题", summary, prompt, captureCanvas = true)

enum class TeachingStage(val label: String, private val rules: String, val cards: List<LessonCard>) {
    PRIMARY(
        "小学",
        "语气亲切，结合生活情景，用算术方法讲清算理。优先用线段图、实物类比和割补法，不使用初中方程、代数技巧或超纲符号。",
        listOf(
            handwriting("识别画布上的题目，\n用算术方法分步讲解",
                "请识别当前画布手写题，用小学生能懂的算术方法分步讲清算理，不列初中方程。标出易错点，并附 1 道同类题。"),
            LessonCard("应用题画图演示", "用线段图拆解行程问题\n或鸡兔同笼问题",
                "请选择一道鸡兔同笼或行程应用题，先给出题目，再画出标明数量关系的线段图，按课堂板书顺序逐步引导学生解答。"),
            LessonCard("图形割补与面积", "用动态割补和平移\n推导图形面积公式",
                "请用割补法推导平行四边形的面积。说明画高、剪开、平移和拼成长方形的过程，解释面积为什么不变，给出 GeoGebra 动态平移演示步骤。"),
            LessonCard("易错点与口算变式", "梳理常见计算错误，\n安排三道分层练习",
                "请整理分数加减法或小数乘除法中的高频错误，用错例解释原因，出 3 道由易到难的课堂巩固题，答案另列。")
        )
    ),
    MIDDLE(
        "初中",
        "对标初中数学新课标，重视数形结合、分类讨论和中考题型。几何证明逐步写明条件、依据和结论。严禁使用高中导数、向量或洛必达法则。",
        listOf(
            handwriting("识别画布上的题目，\n给出板书步骤与变式题",
                "请识别当前画布数学题，给出适合课堂板书的规范分步解答，标明学生易错点，并附 1 道中考风格的变式题。"),
            LessonCard("函数图像动态演示", "观察二次函数系数变化\n对抛物线的影响",
                "请讲解二次函数 y = ax^2 + bx + c 中 a、b、c 对图像的影响。给出可发送到 GeoGebra 的独立函数公式，生成三个滑动条的设置和逐个改变系数的演示步骤，说明 a = 0 的情况。"),
            LessonCard("几何辅助线思路", "梳理全等、相似与圆\n的常见辅助线作法",
                "请总结三角形全等、相似及圆中常见辅助线的构造思路，给出典型例题、规范证明和课堂启发式提问。"),
            LessonCard("动点与最值拆解", "用不同方法拆解\n将军饮马与动点最值",
                "请用一道初中几何将军饮马问题分步拆解动点最值模型，比较不同解法，说明取到最值的条件，并给出动态作图演示建议。")
        )
    ),
    HIGH(
        "高中",
        "严格遵循高中数学新课标，不使用定积分或大学数学方法。突出通性通法，按高考答题要求拆解采分点，适时结合 GeoGebra 2D 或 3D 演示。",
        listOf(
            handwriting("识别画布上的题目，\n给出答题步骤与采分点",
                "请识别当前画布数学题，按高考阅卷标准给出规范分步解答、关键采分点、避坑提示和一道拓展变式题。"),
            LessonCard("导数与零点分析", "分析函数的单调性、\n极值与零点分布",
                "请分析函数 f(x) = x^3 - 3x 的单调区间、极值点与零点分布，给出导数符号表、可发送到 GeoGebra 的独立函数公式和作图步骤。"),
            LessonCard("圆锥曲线动态探究", "推导椭圆焦点三角形\n面积公式并动态作图",
                "请推导椭圆焦点三角形的面积公式，给出课堂板书步骤、适用条件和 GeoGebra 动态演示参数，说明怎样拖动椭圆上的点观察面积变化。"),
            LessonCard("立体几何空间演示", "从建系到求法向量，\n直观理解二面角",
                "请结合例题总结空间直角坐标系的建系技巧、法向量求法与二面角计算，说明如何判断锐钝角，并给出 GeoGebra 3D 视图演示建议。")
        )
    );

    val systemPrompt: String
        get() = "你是 MathBoard Studio 的数学教学助手。当前学段为${label}。$rules" +
            "如果题目超出该学段，请说明原因并提供学段内可理解的替代问题。图片不清晰时先询问缺失条件，不能猜题。" +
            "用简洁中文和结构化 Markdown 分步讲解，独立公式使用 $$...$$ 块级 LaTeX。作图指令与讲解分开，未实际执行时请勿声称已完成作图。"

    // Orca agentSession.send only accepts user message blocks.
    fun lanQuestion(question: String) = "【本轮教学要求】\n$systemPrompt\n\n【用户问题】\n$question"

    fun effectiveSystemPrompt(customOverride: String? = null, extraInstruction: String? = null): String {
        val base = customOverride?.trim()?.takeIf { it.isNotEmpty() } ?: systemPrompt
        val extra = extraInstruction?.trim().orEmpty()
        return if (extra.isEmpty()) base else "$base\n\n【教师补充要求】\n$extra"
    }

    fun effectiveLanQuestion(
        question: String,
        customOverride: String? = null,
        extraInstruction: String? = null
    ): String = "【本轮教学要求】\n${effectiveSystemPrompt(customOverride, extraInstruction)}\n\n【用户问题】\n$question"

    companion object {
        fun restore(name: String?) = entries.firstOrNull { it.name == name } ?: MIDDLE
    }
}

@kotlinx.serialization.Serializable
data class CustomQuickPrompt(
    val id: String,
    val title: String,
    val prompt: String,
    val captureCanvas: Boolean = false
)
