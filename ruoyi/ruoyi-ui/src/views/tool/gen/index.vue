<template>
  <div class="app-container">
    <el-form :model="queryParams" ref="queryRef" :inline="true" v-show="showSearch">
      <el-form-item label="表名称" prop="tableName">
        <el-input
          v-model="queryParams.tableName"
          placeholder="请输入表名称"
          clearable
          style="width: 200px"
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="表描述" prop="tableComment">
        <el-input
          v-model="queryParams.tableComment"
          placeholder="请输入表描述"
          clearable
          style="width: 200px"
          @keyup.enter="handleQuery"
        />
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
          icon="Download"
          :disabled="multiple"
          @click="handleGenTable()"
          v-hasPermi="['tool:gen:code']"
        >生成</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button
          type="info"
          plain
          icon="Upload"
          @click="openImportTable"
          v-hasPermi="['tool:gen:import']"
        >导入</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button
          type="success"
          plain
          icon="Edit"
          :disabled="single"
          @click="handleEditTable()"
          v-hasPermi="['tool:gen:edit']"
        >修改</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button
          type="danger"
          plain
          icon="Delete"
          :disabled="multiple"
          @click="handleDelete()"
          v-hasPermi="['tool:gen:remove']"
        >删除</el-button>
      </el-col>
      <right-toolbar v-model:showSearch="showSearch" @queryTable="getList"></right-toolbar>
    </el-row>

    <el-table ref="genRef" v-loading="loading" :data="tableList" @selection-change="handleSelectionChange" :default-sort="defaultSort" @sort-change="handleSortChange">
      <el-table-column type="selection" align="center" width="55"></el-table-column>
      <el-table-column label="序号" type="index" width="50" align="center">
        <template #default="scope">
          <span>{{(queryParams.pageNum - 1) * queryParams.pageSize + scope.$index + 1}}</span>
        </template>
      </el-table-column>
      <el-table-column label="表名称" align="center" prop="tableName" :show-overflow-tooltip="true" />
      <el-table-column label="表描述" align="center" prop="tableComment" :show-overflow-tooltip="true" />
      <el-table-column label="实体" align="center" prop="className" :show-overflow-tooltip="true" />
      <el-table-column label="创建时间" align="center" prop="createTime" width="160" sortable="custom" :sort-orders="['descending', 'ascending']" />
      <el-table-column label="更新时间" align="center" prop="updateTime" width="160" sortable="custom" :sort-orders="['descending', 'ascending']" />
      <el-table-column label="操作" align="center" width="330" class-name="small-padding fixed-width">
        <template #default="scope">
          <el-tooltip content="预览" placement="top">
            <el-button link type="primary" icon="View" @click="handlePreview(scope.row)" v-hasPermi="['tool:gen:preview']"></el-button>
          </el-tooltip>
          <el-tooltip content="编辑" placement="top">
            <el-button link type="primary" icon="Edit" @click="handleEditTable(scope.row)" v-hasPermi="['tool:gen:edit']"></el-button>
          </el-tooltip>
          <el-tooltip content="删除" placement="top">
            <el-button link type="primary" icon="Delete" @click="handleDelete(scope.row)" v-hasPermi="['tool:gen:remove']"></el-button>
          </el-tooltip>
          <el-tooltip content="同步" placement="top">
            <el-button link type="primary" icon="Refresh" @click="handleSynchDb(scope.row)" v-hasPermi="['tool:gen:edit']"></el-button>
          </el-tooltip>
          <el-tooltip content="生成代码" placement="top">
            <el-button link type="primary" icon="Download" @click="handleGenTable(scope.row)" v-hasPermi="['tool:gen:code']"></el-button>
          </el-tooltip>
        </template>
      </el-table-column>
    </el-table>
    <pagination
      v-show="total>0"
      :total="total"
      v-model:page="queryParams.pageNum"
      v-model:limit="queryParams.pageSize"
      @pagination="getList"
    />
    <!-- 预览界面 -->
    <el-dialog :title="preview.title" v-model="preview.open" width="80%" top="5vh" append-to-body class="scrollbar">
      <el-tabs v-model="preview.activeName">
        <el-tab-pane
          v-for="(value, key) in preview.data"
          :label="String(key).substring(String(key).lastIndexOf('/')+1,String(key).indexOf('.vm'))"
          :name="String(key).substring(String(key).lastIndexOf('/')+1,String(key).indexOf('.vm'))"
          :key="value"
        >
          <el-link underline="never" icon="DocumentCopy" v-copyText="value" v-copyText:callback="copyTextSuccess" style="float:right">&nbsp;复制</el-link>
          <pre>{{ value }}</pre>
        </el-tab-pane>
      </el-tabs>
    </el-dialog>
    <import-table ref="importRef" @ok="handleQuery" />
  </div>
</template>

<script setup lang="ts" name="Gen">
import { listTable, previewTable, delTable, genCode, synchDb } from "@/api/tool/gen"
import importTable from "./importTable.vue"
import type { GenTable, GenQueryParams } from '@/types/api/tool/gen'
import type { FormInstance, TableInstance } from 'element-plus'
import { addDateRange } from '@/utils/ruoyi'
import modal from '@/plugins/modal'
import download from '@/plugins/download'
import tab from '@/plugins/tab'

const route = useRoute()
const queryRef = ref<FormInstance>()
const genRef = ref<TableInstance>()
const importRef = ref<InstanceType<typeof importTable>>()

const tableList = ref<GenTable[]>([])
const loading = ref<boolean>(true)
const showSearch = ref<boolean>(true)
const ids = ref<number[]>([])
const single = ref<boolean>(true)
const multiple = ref<boolean>(true)
const total = ref<number>(0)
const tableNames = ref<string[]>([])
const dateRange = ref<string[]>([])
const uniqueId = ref<string>("")
const defaultSort = { prop: "createTime", order: "descending" } as const

const queryParams = ref<GenQueryParams & { pageNum: number; pageSize: number }>({
  pageNum: 1,
  pageSize: 10,
  tableName: undefined,
  tableComment: undefined,
  orderByColumn: defaultSort.prop,
  isAsc: defaultSort.order
})
const preview = reactive({
  open: false,
  title: "代码预览",
  data: {} as Record<string, string>,
  activeName: "domain.java"
})

onActivated(() => {
  const time = route.query.t
  if (typeof time === 'string' && time !== uniqueId.value) {
    uniqueId.value = time
    const page = typeof route.query.pageNum === 'string' ? Number(route.query.pageNum) : 1
    queryParams.value.pageNum = Number.isSafeInteger(page) && page > 0 ? page : 1
    dateRange.value = []
    queryRef.value?.resetFields()
    getList()
  }
})

/** 查询表集合 */
function getList() {
  loading.value = true
  listTable(addDateRange(queryParams.value, dateRange.value)).then(response => {
    tableList.value = response.rows
    total.value = response.total
  }).finally(() => {
    loading.value = false
  })
}

/** 搜索按钮操作 */
function handleQuery() {
  queryParams.value.pageNum = 1
  getList()
}

/** 生成代码操作 */
function handleGenTable(row?: GenTable) {
  const tbNames = row ? row.tableName : tableNames.value
  if (!tbNames?.length) {
    modal.msgError("请选择要生成的数据")
    return
  }
  if (row?.genType === "1" && row.tableName) {
    genCode(row.tableName).then(() => {
      modal.msgSuccess("成功生成到自定义路径：" + row.genPath)
    })
  } else {
    const zipName = Array.isArray(tbNames) ? "ruoyi.zip" : tbNames + ".zip"
    download.zip("/tool/gen/batchGenCode?tables=" + encodeURIComponent(String(tbNames)), zipName)
  }
}

/** 同步数据库操作 */
function handleSynchDb(row: GenTable) {
  const tableName = row.tableName
  if (!tableName) return
  modal.confirm('确认要强制同步"' + tableName + '"表结构吗？').then(function () {
    return synchDb(tableName)
  }).then(() => {
    modal.msgSuccess("同步成功")
  }).catch(() => {})
}

/** 打开导入表弹窗 */
function openImportTable() {
  importRef.value?.show()
}

/** 重置按钮操作 */
function resetQuery() {
  dateRange.value = []
  queryRef.value?.resetFields()
  queryParams.value.pageNum = 1
  genRef.value?.sort(defaultSort.prop, defaultSort.order)
}

/** 预览按钮 */
function handlePreview(row: GenTable) {
  if (row.tableId == null) return
  previewTable(row.tableId).then(response => {
    preview.data = response.data ?? {}
    preview.open = true
    preview.activeName = "domain.java"
  })
}

/** 复制代码成功 */
function copyTextSuccess() {
  modal.msgSuccess("复制成功")
}

// 多选框选中数据
function handleSelectionChange(selection: GenTable[]) {
  const valid = selection.filter((item): item is GenTable & { tableId: number; tableName: string } =>
    item.tableId != null && !!item.tableName)
  ids.value = valid.map(item => item.tableId)
  tableNames.value = valid.map(item => item.tableName)
  single.value = valid.length !== 1 || valid.length !== selection.length
  multiple.value = !valid.length || valid.length !== selection.length
}

/** 排序触发事件 */
function handleSortChange(column: { prop: string | null; order: string | null }) {
  queryParams.value.orderByColumn = column.prop ?? undefined
  queryParams.value.isAsc = column.order ?? undefined
  getList()
}

/** 修改按钮操作 */
function handleEditTable(row?: GenTable) {
  const tableId = row ? row.tableId : ids.value[0]
  const tableName = row ? row.tableName : tableNames.value[0]
  if (!tableId || !tableName) return
  const params = { pageNum: queryParams.value.pageNum }
  tab.openPage("修改[" + tableName + "]生成配置", '/tool/gen-edit/index/' + tableId, params)
}

/** 删除按钮操作 */
function handleDelete(row?: GenTable) {
  const tableIds = row ? row.tableId : ids.value
  if (!tableIds || (Array.isArray(tableIds) && !tableIds.length)) return
  modal.confirm('是否确认删除表编号为"' + tableIds + '"的数据项？').then(function () {
    return delTable(tableIds)
  }).then(() => {
    getList()
    modal.msgSuccess("删除成功")
  }).catch(() => {})
}

getList()
</script>
