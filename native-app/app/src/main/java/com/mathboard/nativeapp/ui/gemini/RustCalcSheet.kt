package com.mathboard.nativeapp.ui.gemini

import android.graphics.RectF
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.canvas.FunctionPlot
import com.mathboard.nativeapp.math.GraphAction
import com.mathboard.nativeapp.math.GraphCalculation
import com.mathboard.nativeapp.math.GraphResult
import com.mathboard.nativeapp.model.GraphCard
import com.mathboard.nativeapp.rust.RustMathCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class CurveRow(val value: TextFieldValue, val color: Int, val hidden: Boolean = false)
private fun input(text: String) = TextFieldValue(text, TextRange(text.length))
private val frequent = listOf(GraphAction.ROOTS, GraphAction.CROSS, GraphAction.EXTREMA, GraphAction.TANGENT, GraphAction.DERIVATIVE)
private val symbols = listOf("x","y","x²","x³","√","π","sin","cos","tan","(",")","÷","+","−","×","^","=")
private val templates = listOf("多项式" to "x^2-1","三角函数" to "sin(x)","根式" to "sqrt(x)","反比例" to "1/x")
private val gap = Arrangement.spacedBy(8.dp)

@Composable
private fun GraphMath(tex: String, modifier: Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Canvas(modifier.semantics { contentDescription = tex }) {
        FunctionPlot.drawMath(drawContext.canvas.nativeCanvas,tex,RectF(0f,0f,size.width,size.height),21.sp.toPx(),color.toArgb())
    }
}

@Composable
private fun CurveCard(index: Int, row: CurveRow, selected: Boolean, editing: Boolean, latex: String?,
                      edit: () -> Unit, done: () -> Unit, change: (CurveRow) -> Unit, remove: () -> Unit) {
    var palette by remember { mutableStateOf(false) }
    val color = Color(row.color)
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Surface(Modifier.fillMaxWidth(), shape = shape, color = scheme.surface,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) color else scheme.outlineVariant)) {
        Row(Modifier.height(64.dp), verticalAlignment=Alignment.CenterVertically) {
            Spacer(Modifier.fillMaxHeight().width(5.dp).background(color))
            Box {
                IconButton(onClick={palette=true}, modifier=Modifier.size(40.dp)) {
                    Box(Modifier.size(17.dp).background(color,CircleShape).semantics { contentDescription="更改曲线颜色" })
                }
                DropdownMenu(expanded=palette, onDismissRequest={palette=false}) {
                    Row(Modifier.padding(horizontal=6.dp)) {
                        FunctionPlot.colors.forEachIndexed { i,c ->
                            IconButton(onClick={change(row.copy(color=c));palette=false}, Modifier.size(40.dp)) {
                                Box(Modifier.size(26.dp).background(Color(c),CircleShape)
                                    .semantics { contentDescription="颜色 ${i+1}" },contentAlignment=Alignment.Center) {
                                    if (c == row.color) Icon(Icons.Rounded.Check,null,tint=Color.White,modifier=Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
            if (editing) {
                val requester = remember { FocusRequester() }
                BasicTextField(row.value, { change(row.copy(value=it)) },
                    Modifier.weight(1f).focusRequester(requester).semantics { contentDescription="函数 ${index+1}" },
                    singleLine=true, textStyle=MaterialTheme.typography.titleMedium.copy(color=scheme.onSurface),
                    cursorBrush=SolidColor(scheme.primary), keyboardOptions=KeyboardOptions(imeAction=ImeAction.Done),
                    keyboardActions=KeyboardActions(onDone={done()}),
                    decorationBox={ inner ->
                        Box(Modifier.fillMaxWidth().height(50.dp),contentAlignment=Alignment.CenterStart) {
                            if (row.value.text.isEmpty()) Text("输入函数或方程",color=scheme.onSurfaceVariant)
                            inner()
                        }
                    })
                LaunchedEffect(index) { requester.requestFocus() }
            } else {
                Box(Modifier.weight(1f).fillMaxHeight().clickable(onClick=edit),contentAlignment=Alignment.CenterStart) {
                    if (latex != null) GraphMath(latex,Modifier.fillMaxWidth().height(58.dp),
                        if (row.hidden) scheme.outline else scheme.onSurface)
                    else Text(row.value.text.ifBlank { "输入函数或方程" },maxLines=1)
                }
            }
            IconButton(onClick={change(row.copy(hidden=!row.hidden))},Modifier.size(40.dp)) {
                Icon(if (row.hidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    if (row.hidden) "显示曲线" else "隐藏曲线", tint=scheme.onSurfaceVariant,modifier=Modifier.size(20.dp))
            }
            IconButton(onClick=remove,Modifier.size(40.dp)) {
                Icon(Icons.Rounded.Close,"删除函数",tint=scheme.onSurfaceVariant,modifier=Modifier.size(19.dp))
            }
        }
    }
}

@Composable
private fun Strip(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp),
        verticalAlignment=Alignment.CenterVertically,content=content)
}

@Composable
private fun Option(text: String, active: Boolean=false, enabled: Boolean=true, click: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick=click,enabled=enabled,shape=RoundedCornerShape(10.dp),
        color=if(active) scheme.primary else scheme.surfaceContainerHigh,
        contentColor=when { !enabled -> scheme.outline; active -> scheme.onPrimary; else -> scheme.onSurface }) {
        Box(Modifier.defaultMinSize(36.dp,38.dp).padding(horizontal=10.dp),contentAlignment=Alignment.Center) {
            Text(text,style=MaterialTheme.typography.labelLarge,maxLines=1)
        }
    }
}

@Composable
internal fun RustCalcSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions, embedded: Boolean = false) {
    val editing = state.graphToEdit
    val base = remember(editing) { editing ?: GraphCard(x=110f,y=140f,expressions=listOf("x^2 - 2x - 3"),
        width=760f,height=460f,yMin=-5.0,yMax=7.0) }
    val rows = remember(base) { base.expressions.mapIndexed { i,s ->
        CurveRow(input(base.inputs.getOrNull(i) ?: s),base.colors.getOrElse(i) { FunctionPlot.colors[i%6] },i in base.hidden)
    }.toMutableStateList() }
    var view by remember { mutableStateOf(base) }
    var selected by remember { mutableIntStateOf(0) }
    var typing by remember { mutableStateOf(false) }
    var analysis by remember { mutableStateOf(false) }
    var a by remember { mutableStateOf("0") }
    var b by remember { mutableStateOf("3") }
    val focus = LocalFocusManager.current
    fun done() { focus.clearFocus(); typing=false }
    val texts = rows.map { it.value.text }
    val hidden = rows.indices.filter { rows[it].hidden }.toSet()
    val visible = rows.indices.filterNot { it in hidden }
    val available = visible - selected
    var other by remember(available) { mutableStateOf(available.firstOrNull()) }
    var op by remember(texts,selected,hidden,view.degrees) { mutableStateOf<GraphAction?>(null) }
    var checked by remember(texts,view.degrees) { mutableStateOf<Result<List<String>>?>(null) }
    var previous by remember { mutableStateOf(base) }
    val expressions = checked?.getOrNull()
    val valid = expressions != null && visible.isNotEmpty()
    val graph = if (expressions == null) previous else view.copy(expressions=expressions,inputs=texts,
        hidden=hidden,colors=rows.map { it.color })
    if (expressions != null) SideEffect { previous = graph }
    LaunchedEffect(texts,view.degrees) {
        delay(90)
        checked = withContext(Dispatchers.Default) {
            runCatching {
                texts.mapIndexed { i,text ->
                    try {
                        val expr = GraphCalculation.expressions(text).singleOrNull()
                            ?: error("请用添加按钮逐条输入")
                        RustMathCore.calculate(expr,RustMathCore.Operation.VALIDATE)
                        check(FunctionPlot.sample(expr,view)!=null) { "无法绘制曲线" }
                        expr
                    } catch (e: Exception) { error("第 ${i+1} 条 · ${e.message}") }
                }
            }
        }
    }
    fun modify(i: Int, row: CurveRow) {
        if (rows[i].value.text != row.value.text || rows[i].hidden != row.hidden) view=view.copy(markers=emptyList())
        rows[i]=row
        if(rows[selected].hidden) {
            rows.indexOfFirst { !it.hidden }.takeIf { it>=0 }?.let { done(); selected=it }
        }
    }
    fun add(s: String) {
        done()
        rows.add(CurveRow(input(s),FunctionPlot.colors.firstOrNull { c -> rows.none { it.color==c } } ?: FunctionPlot.colors[rows.size]))
        selected=rows.lastIndex
        typing=s.isEmpty()
    }
    fun insert(symbol: String) {
        val row = rows[selected]
        val v = row.value
        val str = when(symbol) {
            "√" -> "sqrt()"; "sin","cos","tan" -> "$symbol()"; "x²" -> "x^2"; "x³" -> "x^3"
            "÷" -> "/"; "×" -> "*"; "−" -> "-"; else -> symbol
        }
        val at = v.selection.min
        val text = v.text.replaceRange(at,v.selection.max,str)
        val caret = at+str.length - if(str.endsWith("()")) 1 else 0
        modify(selected,row.copy(value=TextFieldValue(text,TextRange(caret)),hidden=false))
        typing=true
    }
    val command=op
    val rangeKey = if (command in listOf(GraphAction.ROOTS,GraphAction.CROSS,GraphAction.EXTREMA)) view.xMin to view.xMax else null
    var result by remember(command,expressions,selected,other,a,b,rangeKey,view.degrees) { mutableStateOf<GraphResult?>(null) }
    LaunchedEffect(command,expressions,selected,other,a,b,rangeKey,view.degrees) {
        if (!valid || command==null) return@LaunchedEffect
        delay(100)
        val output=withContext(Dispatchers.Default) {
            runCatching { GraphCalculation.evaluate(graph,selected,command,a,b,other) }
                .getOrElse { GraphResult(it.message ?: "请检查输入") }
        }
        result=output
    }
    val scheme=MaterialTheme.colorScheme
    val scroll=rememberScrollState()
    LaunchedEffect(analysis) { scroll.scrollTo(0) }
    BoxWithConstraints(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
        val wide=maxWidth>=830.dp
        val split=maxWidth>=680.dp
        val compact=maxHeight<480.dp
        Surface(Modifier.fillMaxWidth(if(embedded) 1f else if(wide) .85f else .98f).fillMaxHeight(if(embedded) 1f else if(compact) .99f else .91f),
            shape=RoundedCornerShape(if(embedded) 0.dp else 24.dp),shadowElevation=if(embedded) 0.dp else 10.dp,color=scheme.surface) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=if(compact) 3.dp else 11.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=gap) {
                    if(wide) Text("编辑函数图像",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                    Row(Modifier.background(scheme.surfaceContainerHigh,CircleShape).padding(3.dp)) {
                        listOf("函数编辑","图像分析").forEachIndexed { i,label ->
                            val active=analysis==(i==1)
                            Surface(onClick={done();analysis=i==1},shape=CircleShape,
                                color=if(active) scheme.surface else Color.Transparent,shadowElevation=if(active) 1.dp else 0.dp) {
                                Text(label,Modifier.padding(horizontal=12.dp,vertical=8.dp),style=MaterialTheme.typography.labelLarge,
                                    color=if(active) scheme.primary else scheme.onSurfaceVariant)
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(enabled=valid,onClick={
                        actions.onSendLatexToGeoGebra(GraphCalculation.effective(graph.expressions[selected],graph.degrees))
                        state.activeSheet=null
                    },contentPadding=PaddingValues(horizontal=12.dp)) { Text(if(split) "发到 GeoGebra" else "GeoGebra") }
                    Button(enabled=valid,onClick={actions.onSaveGraph(graph);state.activeSheet=null},
                        contentPadding=PaddingValues(horizontal=14.dp)) {
                        if(editing==null && split) Icon(Icons.Rounded.Add,null,Modifier.size(18.dp))
                        Text(if(editing!=null || !split) "保存" else "保存并插入板书")
                    }
                    if(!embedded) IconButton(onClick={state.activeSheet=null},Modifier.size(36.dp)) { Icon(Icons.Rounded.Close,"关闭") }
                }
                HorizontalDivider(color=scheme.outlineVariant)
                val controls: @Composable (Modifier) -> Unit = { modifier ->
                    Column(modifier.background(scheme.surfaceContainerLow).verticalScroll(scroll).padding(14.dp),
                        verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        if(!analysis) {
                            rows.forEachIndexed { i,row ->
                                CurveCard(i,row,i==selected,typing && i==selected,
                                    expressions?.getOrNull(i)?.let { FunctionPlot.formula(it,i) },
                                    edit={selected=i;typing=true}, done=::done,change={modify(i,it)},remove={
                                        done()
                                        if(rows.size==1) {
                                            modify(0,CurveRow(input(""),row.color))
                                            typing=true
                                        } else {
                                            rows.removeAt(i)
                                            selected=rows.indexOfFirst { !it.hidden }.coerceAtLeast(0)
                                            view=view.copy(markers=emptyList())
                                        }
                                    })
                            }
                            if(rows.size<6) OutlinedButton(onClick={add("")},modifier=Modifier.fillMaxWidth()) {
                                Icon(Icons.Rounded.Add,null,Modifier.size(19.dp))
                                Text("添加函数 / 方程")
                            }
                            Strip { symbols.forEach { token -> Option(token) { insert(token) } } }
                            Strip { templates.forEach { (label,s) -> Option(label) {
                                done()
                                modify(selected,rows[selected].copy(value=input(s),hidden=false))
                            } } }
                            HorizontalDivider(color=scheme.outlineVariant)
                        }
                        if(visible.isEmpty()) Text("请至少显示一条曲线",color=scheme.error)
                        checked?.exceptionOrNull()?.message?.let { Text(it,color=scheme.error,style=MaterialTheme.typography.bodySmall) }
                        Strip {
                            Text(if(analysis) "分析曲线" else "快捷分析",style=MaterialTheme.typography.titleSmall)
                            visible.forEach { i -> Option("${'f'+i}(x)",selected==i) { done();selected=i } }
                            if(!analysis) TextButton(onClick={done();analysis=true}) { Text("更多 ›") }
                        }
                        val groups = if(analysis) listOf(frequent,GraphAction.entries.filterNot { it in frequent }) else listOf(frequent)
                        groups.forEach { group ->
                            Strip { group.forEach { action ->
                                Option(action.label,command==action,valid && (action!=GraphAction.CROSS || available.isNotEmpty())) {
                                    done(); op=if(command==action) null else action
                                }
                            } }
                        }
                        if(command==GraphAction.CROSS && available.size>1) Strip {
                            Text("与",style=MaterialTheme.typography.labelMedium)
                            available.forEach { i -> Option("${'f'+i}(x)",other==i) { other=i } }
                            Text("求交点",style=MaterialTheme.typography.labelMedium)
                        }
                        if(command==GraphAction.VALUE || command==GraphAction.TANGENT || command==GraphAction.INTEGRAL) {
                            val integral=command==GraphAction.INTEGRAL
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=gap) {
                                OutlinedTextField(a,{a=it},Modifier.weight(1f),singleLine=true,
                                    label={Text(if(integral) "积分下限 a" else if(command==GraphAction.TANGENT) "切点 x" else "求值点 x")})
                                if(integral) OutlinedTextField(b,{b=it},Modifier.weight(1f),singleLine=true,label={Text("积分上限 b")})
                            }
                        }
                        result?.let { output ->
                            Surface(shape=RoundedCornerShape(14.dp),color=scheme.surface,modifier=Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp),verticalArrangement=gap) {
                                    val tex=output.latex
                                    if(tex==null) Text(output.text,style=MaterialTheme.typography.bodyMedium)
                                    else {
                                        val lines = if(output.markers.size>2) output.markers.chunked(2).map { points ->
                                            points.joinToString(", ") { (x,y) ->
                                                if(command==GraphAction.ROOTS) "x \\approx ${GraphCalculation.number(x)}"
                                                else "(${GraphCalculation.number(x)}, ${GraphCalculation.number(y)})"
                                            }
                                        } else listOf(tex)
                                        lines.forEach { GraphMath(it,Modifier.fillMaxWidth().height(if(lines.size==1) 72.dp else 34.dp)) }
                                        Strip {
                                            if(output.markers.isNotEmpty()) {
                                                val marked=graph.markers.containsAll(output.markers)
                                                Option(if(marked) "取消标注" else "标到图上",marked) {
                                                    view=view.copy(markers=if(marked) view.markers-output.markers.toSet()
                                                        else (view.markers+output.markers).distinct().takeLast(128))
                                                }
                                            }
                                            Option("插入公式") {
                                                actions.onInsertFormulaBlocks(tex)
                                                state.activeSheet=null
                                            }
                                            output.curve?.let { curve ->
                                                if(!view.degrees || !curve.contains(Regex("""(?i)(sin|cos|tan)\("""))) {
                                                    Option("叠加到图像",enabled=rows.size<6 && curve !in graph.expressions) {
                                                        add(curve);analysis=false
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                val plot: @Composable (Modifier) -> Unit = { modifier ->
                    GraphViewport(graph,state.isDarkUi,modifier.padding(horizontal=12.dp,vertical=6.dp),
                        update={ if(expressions!=null) view=it },toggleAngle={
                            done()
                            val trig=texts.any { it.contains(Regex("""(?i)\b(sin|cos|tan)\s*\(""")) }
                            val scale=if(!trig) 1.0 else if(view.degrees) Math.PI/180 else 180/Math.PI
                            val changed=GraphCalculation.transform(view,.5,.5,0.0,0.0,1/scale)
                            view=view.copy(degrees=!view.degrees,markers=emptyList(),xMin=changed.xMin,xMax=changed.xMax)
                        })
                }
                if(split) Row(Modifier.fillMaxSize()) {
                    controls(Modifier.weight(.42f).fillMaxHeight())
                    VerticalDivider(color=scheme.outlineVariant)
                    plot(Modifier.weight(.58f).fillMaxHeight())
                } else Column(Modifier.fillMaxSize()) {
                    plot(Modifier.weight(.46f).fillMaxWidth())
                    controls(Modifier.weight(.54f).fillMaxWidth())
                }
            }
        }
    }
}
