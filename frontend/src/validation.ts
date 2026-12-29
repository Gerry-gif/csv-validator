interface ValidationRecord {
  recordNo: number
  name: string
  email: string
  department: string
  valid: boolean
  errors: string[]
}

export interface ValidationResult {
  id: number
  fileName: string
  uploadedAt: string
  totalCount: number
  validCount: number
  invalidCount: number
  records: ValidationRecord[]
}

export async function validateFile(file: File): Promise<ValidationResult> {
  const body = new FormData()
  body.append('file', file)
  const unknownResult = '未能确认校验结果。请检查服务连接，避免重复提交。'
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
