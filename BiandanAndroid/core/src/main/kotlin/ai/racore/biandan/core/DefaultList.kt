package ai.racore.biandan.core

// 新建待办的默认分类和选分类时的顺序（Swift DataSnapshot.defaultTaskListID / resolvedListID / choiceLists / newTaskChoiceLists）。
// 规则本身在 TodoList.defaultTaskListId，这里只是按快照取值。

/** 新建待办默认放的分类：有「工作」就用它，没有就是待建的「n:工作」。 */
val DataSnapshot.defaultTaskListId: String
    get() = TodoList.defaultTaskListId(lists.map { ListRef(it.id3, it.displayName) })

/** 待建分类已经有同名分类时换成真实 ID（选择器里才能对上选中项）；其余原样返回。 */
fun DataSnapshot.resolvedListId(id: String): String {
    val name = TodoList.pendingName(id) ?: return id
    return lists.firstOrNull { !it.isDefault && it.displayName == name }?.id3 ?: id
}

/** 选分类时的顺序：「未分类」放最后，免得顺手点到。 */
val DataSnapshot.choiceLists: List<TodoList>
    get() = lists.filter { !it.isDefault } + lists.filter { it.isDefault }

/** 新建待办时可选的分类：还没有「工作」时在最前面放一个待建的「工作」。 */
val DataSnapshot.newTaskChoiceLists: List<TodoList>
    get() = if (TodoList.pendingName(defaultTaskListId) != null) listOf(TodoList.pending(TodoList.PREFERRED_NAME)) + choiceLists else choiceLists
