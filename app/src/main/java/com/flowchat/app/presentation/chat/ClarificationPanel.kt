package com.flowchat.app.presentation.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.KeyboardReturn
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flowchat.app.R
import com.flowchat.app.domain.chat.Clarification

private class Paper(dark: Boolean) {
    val surface = if (dark) Color(0xFF2D2C28) else Color(0xFFFFFEFC)
    val ink = if (dark) Color(0xFFF1EEE6) else Color(0xFF292722)
    val muted = if (dark) Color(0xFFBDB7AD) else Color(0xFF736F66)
    val outline = if (dark) Color(0xFF524F48) else Color(0xFFD9D4CA)
    val accent = if (dark) Color(0xFFEFA07A) else Color(0xFFAB4B28)
    val selected = if (dark) Color(0xFF41352D) else Color(0xFFF8EFE7)
    val positive = if (dark) Color(0xFFADD3BD) else Color(0xFF376450)
    val primary = if (dark) Color(0xFFF2EFE9) else Color(0xFF282723)
    val subtle = if (dark) Color(0xFF35342F) else Color(0xFFF5F3EE)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClarificationPanel(
    initial: Clarification, revision: Boolean, save: (Clarification) -> Unit,
    submit: (Clarification) -> Unit, stop: () -> Unit, navigation: (@Composable () -> Unit)? = null
) {
    val paper = Paper(MaterialTheme.colorScheme.background.luminance() < .5f)
    var form by remember { mutableStateOf(initial) }
    val focus = LocalFocusManager.current
    fun change(next: Clarification) {
        if (form.step != next.step || next.folded) focus.clearFocus()
        form = next
        if (!revision) save(next)
    }
    BackHandler(!form.folded && !WindowInsets.isImeVisible) { change(form.copy(folded = true)) }
    val enter = remember { MutableTransitionState(false).apply { targetState = true } }
    BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding().imePadding(), contentAlignment = Alignment.BottomCenter) {
        val compact = maxHeight < 660.dp
        val limit = (maxHeight - when {
            maxHeight < 280.dp -> 12.dp
            maxHeight < 450.dp -> 86.dp
            else -> 136.dp
        }).coerceAtLeast(170.dp)
        AnimatedVisibility(enter, enter = fadeIn(tween(190)) + slideInVertically(tween(260)) { it / 4 }) {
            Surface(Modifier.widthIn(max = 600.dp).fillMaxWidth().heightIn(max = limit)
                .padding(horizontal = 11.dp).padding(bottom = if (maxHeight < 450.dp) 5.dp else 12.dp)
                .animateContentSize(tween(210)).testTag("question-panel"),
                shape = RoundedCornerShape(23.dp), color = paper.surface, contentColor = paper.ink,
                border = BorderStroke(1.dp, paper.outline), shadowElevation = 1.dp) {
                Column(Modifier.padding(horizontal = 13.dp).padding(top = if (compact) 2.dp else 7.dp,
                    bottom = if (compact) 5.dp else 13.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        navigation?.invoke()
                        if (form.folded) {
                            Row(Modifier.weight(1f).clickable { change(form.copy(folded = false)) }
                                .padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(19.dp), paper.accent)
                                Column(Modifier.weight(1f).padding(horizontal = 9.dp)) {
                                    Text(form.current.question, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (form.answer.ready) stringResource(R.string.ask_draft, form.summary(form.step))
                                        else stringResource(R.string.ask_empty), color = paper.muted, fontSize = 12.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(stringResource(R.string.ask_resume), color = paper.accent, fontSize = 13.sp)
                                Icon(Icons.Outlined.KeyboardArrowUp, null, Modifier.size(18.dp), paper.accent)
                            }
                        } else {
                            Row(Modifier.weight(1f).padding(start = 5.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                Text("${form.step + 1} / ${form.questions.size}", color = paper.muted, fontSize = 13.sp)
                                Row(Modifier.widthIn(max = (form.questions.size * 29).dp).weight(1f, fill = false),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    repeat(form.questions.size) { i ->
                                        val color by animateColorAsState(if (i <= form.step) paper.accent else paper.outline, label = "progress")
                                        Spacer(Modifier.weight(1f).height(4.dp).background(color, CircleShape))
                                    }
                                }
                                Text(stringResource(when {
                                    form.current.options.isEmpty() -> R.string.ask_write
                                    form.current.multiple -> R.string.ask_multi
                                    else -> R.string.ask_single
                                }), color = paper.muted, fontSize = 13.sp)
                            }
                        }
                        IconButton(stop, Modifier.size(38.dp).testTag("question-stop")) {
                            Icon(if (revision) Icons.Outlined.Close else Icons.Outlined.StopCircle,
                                stringResource(if (revision) android.R.string.cancel else R.string.stop), Modifier.size(19.dp), paper.muted)
                        }
                        if (!form.folded) IconButton({ change(form.copy(folded = true)) }, Modifier.size(38.dp)) {
                            Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.ask_fold), Modifier.size(21.dp), paper.muted)
                        }
                    }
                    if (!form.folded) {
                        AnimatedContent(form.step, Modifier.weight(1f, fill = false), transitionSpec = {
                            val direction = if (targetState > initialState) 1 else -1
                            (fadeIn(tween(155)) + slideInHorizontally { direction * it / 10 }) togetherWith
                                (fadeOut(tween(100)) + slideOutHorizontally { -direction * it / 10 })
                        }, label = "question") { page ->
                            QuestionChoices(form.copy(step = page), paper, compact) {
                                if (form.step == page) change(form.toggle(it))
                            }
                        }
                        key(form.step) {
                            AnswerField(form, paper, compact) { change(form.change(form.answer.copy(text = it))) }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = if (compact) 6.dp else 13.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            val back = form.step > 0
                            if (back || !form.current.multiple) {
                                TextButton({ change(if (back) form.copy(step = form.step - 1) else form.copy(folded = true)) }) {
                                    if (back) Icon(Icons.Outlined.ChevronLeft, null, Modifier.size(17.dp), paper.muted)
                                    Text(stringResource(if (back) R.string.ask_back else R.string.ask_later), color = paper.muted)
                                }
                                Spacer(Modifier.weight(1f))
                            } else Text(when {
                                form.answer.selected.isNotEmpty() -> stringResource(R.string.ask_count, form.answer.selected.size)
                                form.answer.ready -> stringResource(R.string.ask_custom_used)
                                else -> stringResource(R.string.ask_choose)
                            }, Modifier.weight(1f).padding(start = 5.dp), color = paper.muted, fontSize = 13.sp)
                            val last = form.step == form.questions.lastIndex
                            val page = form.step
                            Button({
                                if (page == form.step && form.answer.ready) {
                                    if (last) { focus.clearFocus(); submit(form) }
                                    else change(form.copy(step = page + 1))
                                }
                            }, enabled = form.answer.ready && (!last || form.complete && (!revision || form.answers != initial.answers)),
                                colors = ButtonDefaults.buttonColors(containerColor = paper.primary, contentColor = paper.surface),
                                contentPadding = PaddingValues(horizontal = 19.dp), modifier = Modifier.heightIn(min = 44.dp)) {
                                Text(stringResource(if (last) R.string.ask_submit else R.string.ask_next), fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.width(9.dp))
                                Icon(if (last) Icons.AutoMirrored.Outlined.KeyboardReturn else Icons.AutoMirrored.Outlined.ArrowForward,
                                    null, Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuestionChoices(form: Clarification, paper: Paper, compact: Boolean, pick: (Int) -> Unit) {
    val multi = form.current.multiple
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(form.current.question, Modifier.padding(start = 5.dp, end = 5.dp, bottom = if (compact) 4.dp else 10.dp),
            fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold)
        form.current.options.forEachIndexed { index, option ->
            val chosen = index in form.answer.selected
            val color by animateColorAsState(if (chosen) paper.selected else Color.Transparent, tween(160), label = "choice")
            Row(Modifier.fillMaxWidth().heightIn(min = if (compact) 48.dp else if (multi) 56.dp else 50.dp)
                .clip(RoundedCornerShape(11.dp)).background(color)
                .toggleable(chosen, role = if (multi) Role.Checkbox else Role.RadioButton) { pick(index) }
                .padding(horizontal = 10.dp, vertical = if (multi || compact) 6.dp else 9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text((index + 1).toString(), Modifier.width(19.dp), fontSize = 13.sp, color = if (chosen) paper.accent else paper.muted)
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(option.title, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 22.sp)
                    if (option.recommended) Text(stringResource(R.string.ask_recommended), color = paper.positive,
                        fontSize = 12.sp, lineHeight = 22.sp)
                    if (option.description.isNotEmpty()) Text(option.description,
                        if (multi) Modifier else Modifier.fillMaxWidth().padding(top = 3.dp), color = paper.muted,
                        fontSize = if (multi) 12.sp else 13.sp, lineHeight = 20.sp)
                }
                val shape = if (multi) RoundedCornerShape(5.dp) else CircleShape
                Box(Modifier.size(18.dp).background(if (chosen) paper.primary else Color.Transparent, shape)
                    .border(1.2.dp, if (chosen) paper.primary else paper.muted, shape), Alignment.Center) {
                    if (chosen) Icon(Icons.Outlined.Check, null, Modifier.size(14.dp), paper.surface)
                }
            }
        }
    }
}

@Composable
private fun AnswerField(form: Clarification, paper: Paper, compact: Boolean, onChange: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(13.dp)
    Row(Modifier.fillMaxWidth().padding(top = if (compact) 6.dp else 14.dp).heightIn(min = 44.dp)
        .background(paper.subtle, shape).border(1.dp, if (focused) paper.accent else Color.Transparent, shape)
        .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Icon(Icons.Outlined.Edit, null, Modifier.size(17.dp), paper.muted)
        BasicTextField(form.answer.text, { if (it.length <= 400) onChange(it) },
            Modifier.weight(1f).onFocusChanged { focused = it.isFocused }.testTag("question-text"),
            textStyle = TextStyle(color = paper.ink, fontSize = 14.sp, lineHeight = 21.sp),
            cursorBrush = SolidColor(paper.accent), maxLines = if (compact) 2 else 4,
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                    if (form.answer.text.isEmpty()) Text(stringResource(if (form.answer.selected.isEmpty())
                        R.string.ask_custom else R.string.ask_note), color = paper.muted, fontSize = 14.sp, lineHeight = 21.sp)
                    field()
                }
            })
        if (form.answer.text.isNotEmpty()) IconButton({ onChange("") }, Modifier.size(32.dp)) {
            Icon(Icons.Outlined.Cancel, stringResource(R.string.ask_erase), Modifier.size(17.dp), paper.muted)
        }
    }
}
