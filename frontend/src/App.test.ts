// @vitest-environment jsdom
import { readFileSync } from 'node:fs'
import { enableAutoUnmount, mount, flushPromises, type VueWrapper } from '@vue/test-utils'
import { afterEach, expect, it, vi } from 'vitest'
import App from './App.vue'

const sample = new File([readFileSync('../samples/sample.csv', 'utf8')], 'sample.csv')
const task = {
  id: 1, fileName: sample.name, uploadedAt: '2026-12-29T03:00:00Z',
  totalCount: 6, validCount: 3, invalidCount: 3,
  records: [
    ['张三', 'zhangsan@example.com', '研发'],
    ['李四', 'lisi@example.com', '测试'],
    ['王五', 'ZHANGSAN@example.com', '运营', '邮箱重复'],
    ['', 'empty@example.com', '研发', '姓名不能为空'],
    ['赵六', 'invalid-email', '财务', '邮箱格式错误'],
    ['孙七,实习', 'sunqi@example.com', '研发'],
  ].map(([name, email, department, ...errors], i) => ({
    recordNo: i + 1, name, email, department, valid: !errors.length, errors,
  })),
}

async function select(wrapper: VueWrapper, file: File) {
  const input = wrapper.get('input[type=file]')
  Object.defineProperty(input.element, 'files', { configurable: true, value: [file] })
  await input.trigger('change')
}

enableAutoUnmount(afterEach)
afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
  history.replaceState(null, '', '/')
})

it('选好文件后提交一次，处理期间禁止重复提交，并展示返回的统计和明细', async () => {
  let finish!: (value: Response) => void
  const request = vi.fn(() => new Promise<Response>(resolve => { finish = resolve }))
  vi.stubGlobal('fetch', request)
  const page = mount(App)
  const submit = page.get('button[type=submit]')
  expect(submit.attributes('disabled')).toBeDefined()
  await select(page, sample)
  expect(page.text()).toContain('sample.csv')
  expect(request).not.toHaveBeenCalled()

  await page.get('form').trigger('submit')
  expect(submit.attributes('disabled')).toBeDefined()
  expect(page.get('input[type=file]').attributes('disabled')).toBeDefined()
  await page.get('form').trigger('submit')
  expect(request).toHaveBeenCalledTimes(1)
  expect(request).toHaveBeenCalledWith('/api/validations', {
    method: 'POST', body: expect.any(FormData),
  })
  const [, init] = vi.mocked(fetch).mock.calls[0]
  expect((init?.body as FormData).get('file')).toBe(sample)

  finish(Response.json(task, { status: 201 }))
  await flushPromises()
  expect(page.findAll('dd').map(d => d.text())).toEqual(['6', '3', '3'])
  const rows = page.findAll('tbody tr')
  expect(rows).toHaveLength(6)
  expect(rows.filter(row => !row.text().includes('不合格')).map(row => row.get('td').text()))
    .toEqual(['1', '2', '6'])
  expect(rows.slice(2, 5).map(row => row.get('td:last-child').text()))
    .toEqual(['邮箱重复', '姓名不能为空', '邮箱格式错误'])
  expect(rows[5].text()).toContain('孙七,实习')

  await select(page, new File([''], 'blank.csv'))
  expect(page.find('table').exists()).toBe(false)
  expect(page.text()).not.toContain('sample.csv')
})

it.each(['误选非 CSV 文件', '拖入多个文件'])('%s 后保留已完成结果，合法换文件才清除', async (action) => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(Response.json(task, { status: 201 })))
  const page = mount(App)
  await select(page, sample)
  await page.get('form').trigger('submit')
  await flushPromises()

  const next = new File(['name,email,department'], 'next.csv')
  if (action === '误选非 CSV 文件') {
    await select(page, new File(['错误类型'], 'wrong.txt'))
  } else {
    await page.get('.picker').trigger('drop', { dataTransfer: { files: [next, sample] } })
  }
  expect(page.get('[role=alert]').text()).toContain('请一次选择一个 .csv 文件')
  expect(page.get('.file-info strong').text()).toBe('sample.csv')
  expect(page.findAll('dd').map(d => d.text())).toEqual(['6', '3', '3'])
  expect(page.findAll('tbody tr')).toHaveLength(6)
  expect(page.get('table').text()).toContain('孙七,实习')

  await select(page, next)
  expect(page.get('.file-info strong').text()).toBe('next.csv')
  expect(page.find('[role=alert]').exists()).toBe(false)
  expect(page.find('table').exists()).toBe(false)
  expect(page.find('dl').exists()).toBe(false)
  expect(fetch).toHaveBeenCalledTimes(1)
})

it('显示文件异常提示，换文件后可重新校验，只有表头时展示零统计', async () => {
  vi.stubGlobal('fetch', vi.fn()
    .mockResolvedValueOnce(Response.json({ code: 'EMPTY_FILE', message: '文件为空' }, { status: 422 }))
    .mockResolvedValueOnce(Response.json({
      ...task, fileName: 'empty.csv', totalCount: 0, validCount: 0, invalidCount: 0, records: [],
    }, { status: 201 })))
  const page = mount(App)
  await select(page, new File([''], 'blank.csv'))
  await page.get('form').trigger('submit')
  await flushPromises()
  expect(page.get('[role=alert]').text()).toContain('文件为空')
  await select(page, new File(['name,email,department'], 'empty.csv'))
  expect(page.find('[role=alert]').exists()).toBe(false)
  await page.get('form').trigger('submit')
  await flushPromises()
  expect(page.findAll('dd').map(d => d.text())).toEqual(['0', '0', '0'])
  expect(page.text()).toContain('没有数据记录')
})

it('网络中断时提示结果未确认，不自动重试', async () => {
  vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')))
  const page = mount(App)
  await select(page, sample)
  await page.get('form').trigger('submit')
  await flushPromises()
  expect(page.get('[role=alert]').text()).toContain('未能确认')
  expect(fetch).toHaveBeenCalledTimes(1)
  expect(page.get('button[type=submit]').attributes('disabled')).toBeUndefined()
})

it('上传后刷新按任务号恢复，筛选不改变统计、序号与下载范围', async () => {
  vi.stubGlobal('fetch', vi.fn()
    .mockResolvedValueOnce(Response.json(task, { status: 201 }))
    .mockResolvedValueOnce(Response.json(task))
    .mockResolvedValueOnce(Response.json({message: '下载失败'}, { status: 500 })))
  const upload = mount(App)
  await select(upload, sample)
  await upload.get('form').trigger('submit')
  await flushPromises()
  expect(location.hash).toBe('#/result/1')
  upload.unmount()

  const page = mount(App)
  await flushPromises()
  expect(vi.mocked(fetch).mock.calls[1][0]).toBe('/api/validations/1')
  const filters = page.findAll('.filters button')
  const numbers = () => page.findAll('tbody tr td:first-child').map(cell => cell.text())
  await filters[1].trigger('click')
  expect(numbers()).toEqual(['1', '2', '6'])
  await filters[2].trigger('click')
  expect(numbers()).toEqual(['3', '4', '5'])
  expect(page.findAll('dd').map(item => item.text())).toEqual(['6', '3', '3'])
  await page.get('.exports button').trigger('click')
  await flushPromises()
  expect(vi.mocked(fetch).mock.calls[2][0]).toBe('/api/validations/1/exports/valid.csv')
  expect(page.get('[role=alert]').text()).toContain('下载失败')
  await filters[0].trigger('click')
  expect(numbers()).toEqual(['1', '2', '3', '4', '5', '6'])
  await visit(page.get('.back').attributes('href'))
  await select(page, new File([''], 'next.csv'))
  expect(page.find('table').exists()).toBe(false)
  expect(location.hash).toBe('#/')
})

async function visit(hash: string | undefined) {
  if (!hash) throw new Error('缺少导航地址')
  history.replaceState(null, '', hash)
  window.dispatchEvent(new Event('hashchange'))
  await flushPromises()
}

it('按接口顺序显示历史，从列表打开详情后仍可筛选、下载，再返回重新读取', async () => {
  vi.stubGlobal('fetch', vi.fn()
    .mockResolvedValueOnce(Response.json([{ ...task, id: 2, fileName: 'new.csv' }, task]))
    .mockResolvedValueOnce(Response.json(task))
    .mockResolvedValueOnce(new Response('name,email,department,record_no,errors'))
    .mockResolvedValueOnce(Response.json([])))
  const page = mount(App)
  await visit(page.get('nav a[href="#/history"]').attributes('href'))
  expect(vi.mocked(fetch).mock.calls[0][0]).toBe('/api/validations')
  const details = page.findAll('a[href^="#/history/"]')
  expect(details.map(link => link.attributes('href'))).toEqual(['#/history/2', '#/history/1'])
  await visit(details[1].attributes('href'))
  expect(vi.mocked(fetch).mock.calls[1][0]).toBe('/api/validations/1')
  expect(page.text()).toContain('sample.csv')
  expect(page.get('time').attributes('datetime')).toBe(task.uploadedAt)
  await page.findAll('.filters button')[1].trigger('click')
  expect(page.findAll('tbody tr')).toHaveLength(3)
  let downloaded = ''
  vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function(this: HTMLAnchorElement) {
    downloaded = this.download
  })
  vi.stubGlobal('URL', class extends URL {
    static createObjectURL = () => 'blob:test'
    static revokeObjectURL = vi.fn()
  })
  await page.findAll('.exports button')[1].trigger('click')
  await flushPromises()
  expect(vi.mocked(fetch).mock.calls[2][0]).toBe('/api/validations/1/exports/invalid.csv')
  expect(downloaded).toBe('invalid.csv')
  await visit(page.get('.back').attributes('href'))
  expect(page.text()).toContain('暂无历史')
})

it('历史加载失败后允许重试，空历史有明确提示', async () => {
  history.replaceState(null, '', '#/history')
  vi.stubGlobal('fetch', vi.fn().mockRejectedValueOnce(new Error()).mockResolvedValueOnce(Response.json([])))
  const page = mount(App)
  await flushPromises()
  expect(page.get('[role=alert]').text()).toContain('历史')
  await page.get('button').trigger('click')
  await flushPromises()
  expect(page.text()).toContain('暂无历史')
})
