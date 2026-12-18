type BilingualText = { zh: string; en: string }
const knowledgeErrors: Record<string, BilingualText> = {
  SERVICE_UNAVAILABLE:{zh:'知识服务暂时不可用，请稍后再试。',en:'Knowledge service is temporarily unavailable. Try again later.'},
  DEPENDENCY_UNAVAILABLE:{zh:'依赖服务暂时不可用，请稍后再试。',en:'A required service is unavailable. Try again later.'},
  NETWORK_ERROR:{zh:'无法连接知识服务，请检查连接。',en:'Cannot connect to the knowledge service. Check the connection.'},
  UNAUTHENTICATED:{zh:'登录已失效，请重新登录。',en:'Your session expired. Sign in again.'},
  FORBIDDEN:{zh:'当前身份无权执行此操作。',en:'Your account cannot perform this operation.'},
  ACTION_DENIED:{zh:'当前身份无权执行此操作。',en:'Your account cannot perform this operation.'},
  RESOURCE_UNAVAILABLE:{zh:'资料不存在或当前不可访问。',en:'The source is missing or unavailable to your account.'},
  CSRF_INVALID:{zh:'请求验证已失效，请刷新页面后重试。',en:'Request verification expired. Refresh the page before trying again.'},
  INVALID_INPUT:{zh:'请求内容不符合要求，请检查输入。',en:'The request is invalid. Check your input.'},
  NOT_FOUND:{zh:'资料不存在或当前不可访问。',en:'The source is missing or unavailable to your account.'},
  CONFLICT:{zh:'资料状态已变化，请刷新后重试。',en:'The source changed. Refresh before trying again.'},
  IMPORT_IN_PROGRESS:{zh:'资料正在导入，请稍后刷新。',en:'Import is in progress. Refresh later.'},
  INVALID_RESPONSE:{zh:'服务响应不符合契约，请联系管理员。',en:'The service response is invalid. Contact an administrator.'},
  SOURCE_VERSION_CHANGED:{zh:'来源版本已变化，请重新检索。',en:'The source version changed. Search again.'},
}
/** Render reviewed codes only. Never echo provider messages, raw source text or unknown codes. */
export function knowledgeErrorMessage(failure: unknown, language: string): string {
  const code = failure && typeof failure === 'object' && 'code' in failure ? failure.code : undefined
  const text = typeof code === 'string' && Object.prototype.hasOwnProperty.call(knowledgeErrors, code) ? knowledgeErrors[code] : undefined
  return (text ?? {zh:'操作未完成，请稍后再试或联系管理员。',en:'The operation did not complete. Try again later or contact an administrator.'})[language === 'zh-CN' ? 'zh' : 'en']
}
export interface KnowledgeStorageInfo {
  available?: boolean; scope?: string; postgresVersion?: string; vectorVersion?: string
  tenantId?: string; embeddingMode?: string; dimensions?: number
}
/** Formal workspace identity comes from authentication, never from a storage response label. */
export function knowledgeStoragePresentation(status: KnowledgeStorageInfo | null | undefined, trustedTenant?: string) {
  const formal = !!trustedTenant || status?.scope === 'authenticated'
  const databaseDetail = !status || status.available === false
    ? { zh:'数据库连接尚未确认', en:'Database connection unconfirmed' }
    : status.postgresVersion && status.vectorVersion
      ? { zh:`PostgreSQL ${status.postgresVersion} · pgvector ${status.vectorVersion}`, en:`PostgreSQL ${status.postgresVersion} · pgvector ${status.vectorVersion}` }
      : { zh:'数据库连接已确认；版本由服务端管理', en:'Connected; versions managed by the service' }
  const dimension = typeof status?.dimensions === 'number' && Number.isInteger(status.dimensions) && status.dimensions > 0 ? ` · ${status.dimensions}D` : ''
  return {
    databaseDetail,
    embeddingDetail: status?.embeddingMode ? `${status.embeddingMode}${dimension}` : '—',
    workspace: trustedTenant || (formal ? '—' : status?.tenantId || '—'),
    scopeDetail: formal
      ? { zh:'当前租户知识范围 · 事实记忆属于当前用户', en:'Current tenant knowledge · personal confirmed facts' }
      : { zh:'课堂演示范围', en:'Classroom demonstration scope' },
  }
}
export interface EmbeddingPresentation {
  kind: 'unconfirmed' | 'demo' | 'http'
  title: BilingualText
  warning: BilingualText
}

/** Provider identity comes from the service; unknown modes never acquire an inferred quality claim. */
export function embeddingPresentation(identity: string | null | undefined): EmbeddingPresentation {
  if (identity?.startsWith('deterministic-demo-')) return {
    kind: 'demo',
    title: { zh: '演示向量 · 非语义模型', en: 'Demo vectors · not semantic' },
    warning: {
      zh: '当前使用确定性演示 Embedding 验证持久化与向量查询，距离仅供工程演示，不能据此评价中文语义召回质量。',
      en: 'Deterministic demo embeddings verify storage and vector queries. Distances do not demonstrate Chinese semantic retrieval quality.',
    },
  }
  if (identity?.startsWith('http:')) return {
    kind: 'http',
    title: { zh: '真实服务 Embedding', en: 'Live-service embedding' },
    warning: {
      zh: '服务端已配置 HTTP Embedding 模型；实际调用失败不会回退演示向量。连接与检索成功不代表召回质量已经验收，仍需固定评测集验证。',
      en: 'The service is configured with an HTTP embedding model. Failed calls do not fall back to demo vectors. Connectivity and retrieval do not establish recall quality; evaluate a fixed dataset separately.',
    },
  }
  return {
    kind: 'unconfirmed',
    title: { zh: 'Embedding 模式待确认', en: 'Embedding mode unconfirmed' },
    warning: {
      zh: '请先连接服务并核对 Embedding 模式与维度。尚未确认的模式不代表已完成向量生成或语义检索验收。',
      en: 'Connect to the service and verify the embedding mode and dimensions. An unconfirmed mode does not establish vector generation or semantic retrieval acceptance.',
    },
  }
}
