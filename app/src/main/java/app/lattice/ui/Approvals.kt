@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package app.lattice.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.lattice.data.*
import kotlinx.serialization.json.*

@Composable fun ApprovalCard(a: Approval,onDecision: (String) -> Unit) {
    var expanded by remember(a.id) { mutableStateOf(true) }
    Surface(shape = RoundedCornerShape(20.dp),color = MaterialTheme.colorScheme.primaryContainer,modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Column(Modifier.padding(15.dp)) {
            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded },verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.Security,null,Modifier.size(20.dp)); Text("Approval needed · ${a.action}",style = MaterialTheme.typography.titleSmall,modifier = Modifier.weight(1f).padding(start = 10.dp)); Icon(if(expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,null,Modifier.size(18.dp)) }
            if(expanded) {
                Text((a.message.takeIf { it.isNotBlank() }?.plus("\n") ?: "") + a.resources.joinToString("\n"),style = MaterialTheme.typography.bodySmall,modifier = Modifier.padding(top = 12.dp).heightIn(max = 130.dp).verticalScroll(rememberScrollState()))
                Row(Modifier.fillMaxWidth().padding(top = 12.dp),horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { onDecision("reject") },modifier = Modifier.weight(1f)) { Text("Deny") }
                    Button(onClick = { onDecision("always") },modifier = Modifier.weight(1f)) { Text("Always allow") }
                }
                Text("Approval is remembered for matching requests.",style = MaterialTheme.typography.labelSmall,modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable fun FormCard(form: PendingForm,onReply: (JsonElement) -> Unit,onReject: () -> Unit) {
    var expanded by remember(form.id) { mutableStateOf(false) }
    val answers = remember(form.id) { mutableStateMapOf<String,JsonElement>() }
    var error by remember(form.id) { mutableStateOf<String?>(null) }
    val fields = form.fields.mapIndexed { index,raw ->
        if(!form.legacy) raw.o() else { val x = raw.o(); obj("key" to index.toString().j(),"type" to (if(x["multiple"].b()) "multiselect" else "string").j(),"title" to x["question"],"description" to x["header"],"required" to JsonPrimitive(true),"custom" to JsonPrimitive(x["custom"].b(true)),"options" to JsonArray(x["options"].a().map { o -> obj("value" to o.o()["label"],"label" to o.o()["label"],"description" to o.o()["description"]) })) }
    }
    LaunchedEffect(form.id) { fields.forEach { f -> (f["default"] ?: if(f["type"].s() == "boolean") JsonPrimitive(false) else null)?.let { answers[f["key"].s()] = it } } }
    fun visible(f: JsonObject): Boolean = FormRules.visible(f,answers)
    Surface(shape = RoundedCornerShape(20.dp),color = MaterialTheme.colorScheme.surfaceContainerHigh,modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Column(Modifier.padding(15.dp)) {
            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded },verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.Quiz,null,Modifier.size(20.dp)); Text(form.title,style = MaterialTheme.typography.titleSmall,modifier = Modifier.weight(1f).padding(start = 10.dp),maxLines = 2); Icon(if(expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,null,Modifier.size(18.dp)) }
            if(expanded) {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    fields.filter(::visible).forEach { f ->
                        val key = f["key"].s(); val type = f["type"].s(); val options = f["options"].a()
                        Text(f["title"].s(key) + if(f["required"].b()) " *" else "",fontWeight = FontWeight.Medium,modifier = Modifier.padding(top = 15.dp))
                        if(f["description"].s().isNotBlank()) Text(f["description"].s(),style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
                        when {
                            type == "boolean" -> Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(answers[key].b(),{ answers[key] = JsonPrimitive(it) }); Text("Yes",style = MaterialTheme.typography.bodyMedium) }
                            options.isNotEmpty() -> {
                                options.forEach { raw -> val o = raw.o(); val value = o["value"].s(o["label"].s()); val selected = if(type == "multiselect") value in answers[key].a().map { it.s() } else answers[key].s() == value
                                    Row(Modifier.fillMaxWidth().clickable { if(type == "multiselect") { val list = answers[key].a().map { it.s() }.toMutableList(); if(selected) list.remove(value) else list.add(value); answers[key] = JsonArray(list.map { it.j() }) } else answers[key] = value.j() },verticalAlignment = Alignment.CenterVertically) {
                                        if(type == "multiselect") Checkbox(selected,null) else RadioButton(selected,null)
                                        Column { Text(o["label"].s(value),style = MaterialTheme.typography.bodyMedium); if(o["description"].s().isNotBlank()) Text(o["description"].s(),style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                    }
                                }
                                if(f["custom"].b()) { var custom by remember(form.id,key) { mutableStateOf("") }; OutlinedTextField(custom,{ custom = it; answers[key] = if(type == "multiselect") JsonArray(it.split(',').map { t -> t.trim().j() }) else it.j() },label = { Text(if(type == "multiselect") "Other (comma separated)" else "Other answer") },modifier = Modifier.fillMaxWidth()) }
                            }
                            type in listOf("string","number","integer") -> OutlinedTextField(answers[key].s(),{ text -> answers[key] = if(type == "number") text.toDoubleOrNull()?.let(::JsonPrimitive) ?: text.j() else if(type == "integer") text.toLongOrNull()?.let(::JsonPrimitive) ?: text.j() else text.j() },placeholder = { Text(f["placeholder"].s()) },keyboardOptions = KeyboardOptions(keyboardType = if(type in listOf("number","integer")) KeyboardType.Number else KeyboardType.Text),modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics { contentDescription = "Form field $key" })
                            else -> Text("This field type ($type) requires the OpenWork desktop client. This form cannot be submitted safely here.",color = MaterialTheme.colorScheme.error,style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    error?.let { Text(it,color = MaterialTheme.colorScheme.error,style = MaterialTheme.typography.bodySmall,modifier = Modifier.padding(top = 10.dp)) }
                }
                Row(Modifier.padding(top = 12.dp),horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onReject,modifier = Modifier.weight(1f)) { Text("Dismiss") }
                    Button(onClick = {
                        val shown = fields.filter { FormRules.active(it,answers) }
                        val invalid = shown.any { f -> !FormRules.valid(f,answers[f["key"].s()]) }
                        if(invalid) error = "Check required fields, allowed choices and numeric/length limits. Unsupported fields need the desktop client. The server also validates your answer."
                        else if(form.legacy) onReply(JsonArray(fields.map { f -> val a = answers[f["key"].s()]; if(a is JsonArray) a else JsonArray(listOfNotNull(a)) }))
                        else onReply(JsonObject(answers.filterKeys { key -> shown.any { it["key"].s() == key } }))
                    },modifier = Modifier.weight(1f)) { Text("Submit") }
                }
            }
        }
    }
}
