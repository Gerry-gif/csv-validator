interface ValidationRecord {
  recordNo: number
  name: string
  email: string
  department: string
  valid: boolean
  errors: string[]
}

export interface ValidationSummary {
  id: number
  fileName: string
  uploadedAt: string
  totalCount: number
  validCount: number
  invalidCount: number
}

export interface ValidationResult extends ValidationSummary {
  records: ValidationRecord[]
}

export async function validateFile(file: File): Promise<ValidationResult> {
  const body = new FormData()
  body.append('file', file)
  const unknownResult = '未能确认校验结果。请先查看历史记录，避免重复提交。'
  let response: Response
  try {
    response = await fetch('/api/validations', { method: 'POST', body })
  } catch {
    throw new Error(unknownResult)
  }

  const data = await response.json().catch(() => null)
  if (response.status === 201 && Array.isArray(data?.records)) return data
  if (data?.code && data.message) throw new Error(data.message)
  if (response.status === 413) throw new Error('文件过大，请减小文件后重试。')
  throw new Error(unknownResult)
}

export type ExportFile = 'valid.csv' | 'invalid.csv'

async function request(path: string, message: string) {
  const response = await fetch('/api/validations' + path).catch(() => null)
  if (!response) throw new Error(message)
  if (!response.ok) {
    const error = await response.json().catch(() => null)
    throw new Error(error?.message || message)
  }
  return response
}

export async function listValidations(): Promise<ValidationSummary[]> {
  const response = await request('', '历史记录加载失败，请检查服务连接。')
  return response.json()
}

export async function getValidation(id: string): Promise<ValidationResult> {
  const response = await request('/' + id, '校验详情加载失败，请检查服务连接。')
  return response.json()
}

export async function downloadResult(id: number, filename: ExportFile) {
  const response = await request(`/${id}/exports/${filename}`, '下载失败，请检查服务连接。')
  const url = URL.createObjectURL(await response.blob())
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = filename
  anchor.click()
  setTimeout(URL.revokeObjectURL, 1000, url)
}
