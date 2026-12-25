<template>
   <div class="app-container">
      <el-form :model="queryParams" ref="queryRef" v-show="showSearch" :inline="true" label-width="68px">
         <el-form-item label="角色名称" prop="roleName">
            <el-input
               v-model="queryParams.roleName"
               placeholder="请输入角色名称"
               clearable
               style="width: 240px"
               @keyup.enter="handleQuery"
            />
         </el-form-item>
         <el-form-item label="权限字符" prop="roleKey">
            <el-input
               v-model="queryParams.roleKey"
               placeholder="请输入权限字符"
               clearable
               style="width: 240px"
               @keyup.enter="handleQuery"
            />
         </el-form-item>
         <el-form-item label="状态" prop="status">
            <el-select
               v-model="queryParams.status"
               placeholder="角色状态"
               clearable
               style="width: 240px"
            >
               <el-option
                  v-for="dict in sys_normal_disable"
                  :key="dict.value"
                  :label="dict.label"
                  :value="dict.value"
               />
            </el-select>
         </el-form-item>
         <el-form-item label="创建时间" style="width: 308px">
            <el-date-picker
               v-model="dateRange"
               value-format="YYYY-MM-DD"
               type="daterange"
               range-separator="-"
               start-placeholder="开始日期"
               end-placeholder="结束日期"
            ></el-date-picker>
         </el-form-item>
         <el-form-item>
            <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
            <el-button icon="Refresh" @click="resetQuery">重置</el-button>
         </el-form-item>
      </el-form>
      <el-row :gutter="10" class="mb8">
         <el-col :span="1.5">
            <el-button
               type="primary"
               plain
               icon="Plus"
               @click="handleAdd"
               v-hasPermi="['system:role:add']"
            >新增</el-button>
         </el-col>
         <el-col :span="1.5">
            <el-button
               type="success"
               plain
               icon="Edit"
               :disabled="single"
               @click="handleUpdate()"
               v-hasPermi="['system:role:edit']"
            >修改</el-button>
         </el-col>
         <el-col :span="1.5">
            <el-button
               type="danger"
               plain
               icon="Delete"
               :disabled="multiple"
               @click="handleDelete()"
               v-hasPermi="['system:role:remove']"
            >删除</el-button>
         </el-col>
         <el-col :span="1.5">
            <el-button
               type="warning"
               plain
               icon="Download"
               @click="handleExport"
               v-hasPermi="['system:role:export']"
            >导出</el-button>
         </el-col>
         <right-toolbar v-model:showSearch="showSearch" @queryTable="getList"></right-toolbar>
      </el-row>

      <!-- 表格数据 -->
      <el-table v-loading="loading" :data="roleList" @selection-change="handleSelectionChange">
         <el-table-column type="selection" width="55" align="center" />
         <el-table-column label="角色编号" prop="roleId" width="120" />
         <el-table-column label="角色名称" prop="roleName" :show-overflow-tooltip="true" width="150" />
         <el-table-column label="权限字符" prop="roleKey" :show-overflow-tooltip="true" width="150" />
         <el-table-column label="显示顺序" prop="roleSort" width="100" />
         <el-table-column label="状态" align="center" width="100">
            <template #default="scope">
               <el-switch
                  v-model="scope.row.status"
                  active-value="0"
                  inactive-value="1"
                  @change="handleStatusChange(scope.row)"
               ></el-switch>
            </template>
         </el-table-column>
         <el-table-column label="创建时间" align="center" prop="createTime">
            <template #default="scope">
               <span>{{ parseTime(scope.row.createTime) }}</span>
            </template>
         </el-table-column>
         <el-table-column label="操作" align="center" class-name="small-padding fixed-width">
            <template #default="scope">
              <el-tooltip content="修改" placement="top" v-if="scope.row.roleId !== 1">
                <el-button link type="primary" icon="Edit" @click="handleUpdate(scope.row)" v-hasPermi="['system:role:edit']"></el-button>
              </el-tooltip>
              <el-tooltip content="删除" placement="top" v-if="scope.row.roleId !== 1">
                <el-button link type="primary" icon="Delete" @click="handleDelete(scope.row)" v-hasPermi="['system:role:remove']"></el-button>
              </el-tooltip>
              <el-tooltip content="数据权限" placement="top" v-if="scope.row.roleId !== 1">
                <el-button link type="primary" icon="CircleCheck" @click="handleDataScope(scope.row)" v-hasPermi="['system:role:edit']"></el-button>
              </el-tooltip>
              <el-tooltip content="分配用户" placement="top" v-if="scope.row.roleId !== 1">
                <el-button link type="primary" icon="User" @click="handleAuthUser(scope.row)" v-hasPermi="['system:role:edit']"></el-button>
              </el-tooltip>
            </template>
         </el-table-column>
      </el-table>

      <pagination
         v-show="total > 0"
         :total="total"
         v-model:page="queryParams.pageNum"
         v-model:limit="queryParams.pageSize"
         @pagination="getList"
      />

      <!-- 添加或修改角色配置对话框 -->
      <el-dialog :title="title" :model-value="!!editor && editor.kind !== 'dept'" :before-close="cancel" width="500px" append-to-body>
         <el-form ref="roleRef" v-loading="!ready" :disabled="!ready || saving" :model="form" :rules="rules" label-width="100px">
            <el-form-item label="角色名称" prop="roleName">
               <el-input v-model="form.roleName" placeholder="请输入角色名称" />
            </el-form-item>
            <el-form-item prop="roleKey">
               <template #label>
                  <span>
                     <el-tooltip content="控制器中定义的权限字符，如：@PreAuthorize(`@ss.hasRole('admin')`)" placement="top">
                        <el-icon><question-filled /></el-icon>
                     </el-tooltip>
                     权限字符
                  </span>
               </template>
               <el-input v-model="form.roleKey" placeholder="请输入权限字符" />
            </el-form-item>
            <el-form-item label="角色顺序" prop="roleSort">
               <el-input-number v-model="form.roleSort" controls-position="right" :min="0" />
            </el-form-item>
            <el-form-item label="状态">
               <el-radio-group v-model="form.status">
                  <el-radio
                     v-for="dict in sys_normal_disable"
                     :key="dict.value"
                     :value="dict.value"
                  >{{ dict.label }}</el-radio>
               </el-radio-group>
            </el-form-item>
            <el-form-item label="菜单权限">
               <el-checkbox v-model="menuExpand" @change="handleCheckedTreeExpand(Boolean($event), 'menu')">展开/折叠</el-checkbox>
               <el-checkbox v-model="menuNodeAll" @change="handleCheckedTreeNodeAll(Boolean($event), 'menu')">全选/全不选</el-checkbox>
               <el-checkbox v-model="form.menuCheckStrictly" @change="handleCheckedTreeConnect(Boolean($event), 'menu')">父子联动</el-checkbox>
               <el-tree
                  class="tree-border"
                  :data="menuOptions"
                  show-checkbox
                  ref="menuRef"
                  node-key="id"
                  :check-strictly="!form.menuCheckStrictly"
                  empty-text="加载中，请稍候"
                  :props="{ label: 'label', children: 'children' }"
               ></el-tree>
            </el-form-item>
            <el-form-item label="备注">
               <el-input v-model="form.remark" type="textarea" placeholder="请输入内容"></el-input>
            </el-form-item>
         </el-form>
         <template #footer>
            <div class="dialog-footer">
               <el-button type="primary" :disabled="!ready" :loading="saving" @click="submitForm">确 定</el-button>
               <el-button :disabled="saving" @click="cancel">取 消</el-button>
            </div>
         </template>
      </el-dialog>

      <!-- 分配角色数据权限对话框 -->
      <el-dialog :title="title" :model-value="editor?.kind === 'dept'" :before-close="cancel" width="500px" append-to-body>
         <el-form v-loading="!ready" :disabled="!ready || saving" :model="form" label-width="80px">
            <el-form-item label="角色名称">
               <el-input v-model="form.roleName" :disabled="true" />
            </el-form-item>
            <el-form-item label="权限字符">
               <el-input v-model="form.roleKey" :disabled="true" />
            </el-form-item>
            <el-form-item label="权限范围">
               <el-select v-model="form.dataScope" @change="dataScopeSelectChange">
                  <el-option
                     v-for="item in dataScopeOptions"
                     :key="item.value"
                     :label="item.label"
                     :value="item.value"
                  ></el-option>
               </el-select>
            </el-form-item>
            <el-form-item label="数据权限" v-show="form.dataScope === '2'">
               <el-checkbox v-model="deptExpand" @change="handleCheckedTreeExpand(Boolean($event), 'dept')">展开/折叠</el-checkbox>
               <el-checkbox v-model="deptNodeAll" @change="handleCheckedTreeNodeAll(Boolean($event), 'dept')">全选/全不选</el-checkbox>
               <el-checkbox v-model="form.deptCheckStrictly" @change="handleCheckedTreeConnect(Boolean($event), 'dept')">父子联动</el-checkbox>
               <el-tree
                  class="tree-border"
                  :data="deptOptions"
                  show-checkbox
                  default-expand-all
                  ref="deptRef"
                  node-key="id"
                  :check-strictly="!form.deptCheckStrictly"
                  empty-text="加载中，请稍候"
                  :props="{ label: 'label', children: 'children' }"
               ></el-tree>
            </el-form-item>
         </el-form>
         <template #footer>
            <div class="dialog-footer">
               <el-button type="primary" :disabled="!ready" :loading="saving" @click="submitForm">确 定</el-button>
               <el-button :disabled="saving" @click="cancel">取 消</el-button>
            </div>
         </template>
      </el-dialog>
   </div>
</template>

<script setup lang="ts" name="Role">
import { addRole, changeRoleStatus, dataScope, delRole, getRole, listRole, updateRole, deptTreeSelect } from "@/api/system/role"
import { roleMenuTreeselect, treeselect as menuTreeselect } from "@/api/system/menu"
import type { SysRole, RoleQueryParams } from '@/types/api/system/role'
import type { TreeSelect } from '@/types/api/common'
import type { TreeInstance } from 'element-plus'

const router = useRouter()
const proxy = getCurrentInstance()!.proxy!
const roleRef = useTemplateRef('roleRef')
const { sys_normal_disable } = useDict("sys_normal_disable")

const roleList = ref<SysRole[]>([])
type Editor = { kind: 'add', roleId?: undefined } | { kind: 'menu' | 'dept', roleId: number }
const editor = shallowRef<Editor>()
const ready = ref(false)
const saving = ref(false)
const loading = ref<boolean>(true)
const showSearch = ref<boolean>(true)
const ids = ref<number[]>([])
const single = ref<boolean>(true)
const multiple = ref<boolean>(true)
const total = ref<number>(0)
const title = ref<string>("")
const dateRange = ref<string[]>([])
const menuOptions = ref<TreeSelect[]>([])
const menuExpand = ref<boolean>(false)
const menuNodeAll = ref<boolean>(false)
const deptExpand = ref<boolean>(true)
const deptNodeAll = ref<boolean>(false)
const deptOptions = ref<TreeSelect[]>([])
const menuRef = useTemplateRef<TreeInstance>('menuRef')
const deptRef = useTemplateRef<TreeInstance>('deptRef')

/** 数据范围选项*/
const dataScopeOptions = ref([
  { value: "1", label: "全部数据权限" },
  { value: "2", label: "自定数据权限" },
  { value: "3", label: "本部门数据权限" },
  { value: "4", label: "本部门及以下数据权限" },
  { value: "5", label: "仅本人数据权限" }
])

const data = reactive({
  form: {} as SysRole,
  queryParams: {
    pageNum: 1,
    pageSize: 10,
    roleName: undefined,
    roleKey: undefined,
    status: undefined
  } as RoleQueryParams,
  rules: {
    roleName: [{ required: true, message: "角色名称不能为空", trigger: "blur" }],
    roleKey: [{ required: true, message: "权限字符不能为空", trigger: "blur" }],
    roleSort: [{ required: true, message: "角色顺序不能为空", trigger: "blur" }]
  },
})

const { queryParams, form, rules } = toRefs(data)

/** 查询角色列表 */
function getList() {
  loading.value = true
  listRole(proxy.addDateRange(queryParams.value, dateRange.value)).then(response => {
    roleList.value = response.rows
    total.value = response.total
    loading.value = false
  })
}

/** 搜索按钮操作 */
function handleQuery() {
  queryParams.value.pageNum = 1
  getList()
}

/** 重置按钮操作 */
function resetQuery() {
  dateRange.value = []
  proxy.resetForm("queryRef")
  handleQuery()
}

/** 删除按钮操作 */
function handleDelete(row?: SysRole) {
  const roleIds = row?.roleId || ids.value
  proxy.$modal.confirm('是否确认删除角色编号为"' + roleIds + '"的数据项?').then(function () {
    return delRole(roleIds)
  }).then(() => {
    getList()
    proxy.$modal.msgSuccess("删除成功")
  }).catch(() => {})
}

/** 导出按钮操作 */
function handleExport() {
  proxy.download("system/role/export", {
    ...queryParams.value,
  }, `role_${new Date().getTime()}.xlsx`)
}

/** 多选框选中数据 */
function handleSelectionChange(selection: SysRole[]) {
  ids.value = selection.map(item => item.roleId!)
  single.value = selection.length != 1
  multiple.value = !selection.length
}

/** 角色状态修改 */
function handleStatusChange(row: SysRole) {
  const text = row.status === "0" ? "启用" : "停用"
  proxy.$modal.confirm('确认要"' + text + '""' + row.roleName + '"角色吗?').then(function () {
    return changeRoleStatus(row.roleId!, row.status!)
  }).then(() => {
    proxy.$modal.msgSuccess(text + "成功")
  }).catch(function () {
    row.status = row.status === "0" ? "1" : "0"
  })
}

/** 更多操作 */
function handleCommand(command: string, row: SysRole) {
  switch (command) {
    case "handleDataScope":
      handleDataScope(row)
      break
    case "handleAuthUser":
      handleAuthUser(row)
      break
    default:
      break
  }
}

/** 分配用户 */
function handleAuthUser(row: SysRole) {
  router.push("/system/role-auth/user/" + row.roleId)
}

/** 与若依原提交规则一致，半选父级也需要保留。 */
function selectedKeys(tree: TreeInstance): number[] {
  return [...tree.getHalfCheckedKeys(), ...tree.getCheckedKeys()].map(key => {
    if (typeof key !== 'number' || !Number.isSafeInteger(key)) throw new Error('Invalid tree key')
    return key
  })
}

async function loadTree(target: Editor) {
  if (target.kind === 'add') {
    const { data } = await menuTreeselect()
    return { nodes: data, checkedKeys: [] }
  }
  if (target.kind === 'dept') {
    const { depts, checkedKeys } = await deptTreeSelect(target.roleId)
    return { nodes: depts, checkedKeys }
  }
  const { menus, checkedKeys } = await roleMenuTreeselect(target.roleId)
  return { nodes: menus, checkedKeys }
}

/** 重置新增的表单以及其他数据  */
function reset() {
  menuRef.value?.setCheckedKeys([])
  deptRef.value?.setCheckedKeys([])
  menuOptions.value = []
  deptOptions.value = []

  menuExpand.value = false
  menuNodeAll.value = false
  deptExpand.value = true
  deptNodeAll.value = false
  form.value = {
    roleId: undefined,
    roleName: undefined,
    roleKey: undefined,
    roleSort: 0,
    status: "0",
    menuIds: [],
    deptIds: [],
    menuCheckStrictly: true,
    deptCheckStrictly: true,
    remark: undefined
  }
  roleRef.value?.clearValidate()
}

function handleAdd() {
  void loadEditor({ kind: 'add' })
}

function handleUpdate(row?: SysRole) {
  const roleId = row?.roleId ?? ids.value[0]
  if (roleId != null) void loadEditor({ kind: 'menu', roleId })
}

function handleDataScope(row: SysRole) {
  if (row.roleId != null) void loadEditor({ kind: 'dept', roleId: row.roleId })
}

/** 每次打开都绑定独立的请求，重开相同角色时也不能接收上次响应。 */
async function loadEditor(target: Editor) {
  if (saving.value) return
  editor.value = target
  ready.value = false
  reset()
  title.value = target.kind === 'dept' ? '分配数据权限' : target.kind === 'add' ? '添加角色' : '修改角色'
  try {
    const [role, { nodes, checkedKeys }] = await Promise.all([
      target.kind === 'add' ? form.value : getRole(target.roleId).then(res => res.data),
      loadTree(target)
    ])
    if (editor.value !== target) return
    if (!role || role.roleId !== target.roleId || !Array.isArray(nodes) || !Array.isArray(checkedKeys)) {
      throw new Error('Invalid role data')
    }
    form.value = role
    if (target.kind === 'menu') form.value.roleSort = Number(role.roleSort)
    const isDept = target.kind === 'dept'
    if (isDept) deptOptions.value = nodes
    else menuOptions.value = nodes
    await nextTick()
    if (editor.value !== target) return
    const tree = isDept ? deptRef.value : menuRef.value
    if (!tree) throw new Error('Missing tree')
    // 部门按整组键回显，菜单逐项设置且不主动级联到子级。
    if (isDept) tree.setCheckedKeys(checkedKeys)
    else checkedKeys.forEach(key => tree.setChecked(key, true, false))
    await nextTick()
    if (editor.value !== target) return
    const restored = new Set(selectedKeys(tree))
    if (checkedKeys.some(key => !restored.has(key))) throw new Error('Incomplete selection')
    ready.value = true
  } catch {
    if (editor.value !== target) return
    cancel()
    proxy.$modal.msgError('角色或权限树加载不完整，请重新打开后再试')
  }
}

/** 展开和全选仍从顶层节点开始，由组件处理父子联动。 */
function handleCheckedTreeExpand(value: boolean, type: 'menu' | 'dept') {
  const tree = type === 'menu' ? menuRef.value : deptRef.value
  for (const row of type === 'menu' ? menuOptions.value : deptOptions.value) {
    const node = row.id == null ? null : tree?.getNode(row.id)
    if (node) node.expanded = value
  }
}

function handleCheckedTreeNodeAll(value: boolean, type: 'menu' | 'dept') {
  const tree = type === 'menu' ? menuRef.value : deptRef.value
  const rows = type === 'menu' ? menuOptions.value : deptOptions.value
  // 关闭父子联动后，勾选父级不会隐式选中子项。
  if (!tree) return
  const checked = new Set(tree.getCheckedKeys())
  const keys: number[] = []
  function collect(nodes: TreeSelect[]) {
    for (const node of nodes) {
      if (node.id != null && (node.disabled ? checked.has(node.id) : value)) keys.push(node.id)
      if (node.children?.length) collect(node.children)
    }
  }
  collect(rows)
  tree.setCheckedKeys(keys)
}

/** 树权限（父子联动） */
function handleCheckedTreeConnect(value: boolean, type: string) {
  if (type == "menu") {
    form.value.menuCheckStrictly = value ? true : false
  } else if (type == "dept") {
    form.value.deptCheckStrictly = value ? true : false
  }
}

/** 保存前再次核对当前角色和回显状态，防止异步表单校验跨越两次编辑。 */
async function submitForm() {
  const target = editor.value
  if (!target || !ready.value || saving.value || form.value.roleId !== target.roleId) return
  if (target.kind !== 'dept' && !await roleRef.value?.validate().catch(() => false)) return
  if (editor.value !== target || !ready.value || saving.value || form.value.roleId !== target.roleId) return
  const tree = target.kind === 'dept' ? deptRef.value : menuRef.value
  if (!tree) return
  saving.value = true
  try {
    const keys = selectedKeys(tree)
    if (target.kind === 'dept') {
      await dataScope({ ...form.value, deptIds: keys })
    } else {
      const save = target.kind === 'add' ? addRole : updateRole
      await save({ ...form.value, menuIds: keys })
    }
    if (editor.value !== target) return
    proxy.$modal.msgSuccess(target.kind === 'add' ? '新增成功' : '修改成功')
    editor.value = undefined
    getList()
  } catch {
    // 接口错误由请求层提示，保留当前表单供核对。
  } finally {
    saving.value = false
  }
}

function cancel() {
  if (!saving.value) editor.value = undefined
}

onDeactivated(cancel)
onBeforeUnmount(() => { editor.value = undefined })

/** 选择角色权限范围触发 */
function dataScopeSelectChange(value: string) {
  if (value !== "2") {
    deptRef.value?.setCheckedKeys([])
  }
}

getList()
</script>
