package com.aibalance.model;

import com.aibalance.i18n.I18n;

/**
 * 支持的 AI 服务提供方。
 */
public enum ProviderId {

    // ===== 国内厂商 =====
    DEEPSEEK("DeepSeek 深度求索", "#4D6BFE", "https://api.deepseek.com",
            "填 DeepSeek 平台 API Key（platform.deepseek.com → API Keys 创建）。工具调用官方余额接口实时显示账户余额，Key 仅保存在本机。",
            "按量付费 · 官方余额", "DeepSeek 主账户", Region.DOMESTIC,
            BillingMode.PAY_AS_YOU_GO),
    MOONSHOT("Kimi 月之暗面（中国区）", "#7C6CEC", "https://api.moonshot.cn",
            "填 Kimi 中国区 API Key（platform.moonshot.cn → API Key 管理）。官方余额接口返回现金余额与代金券明细。",
            "按量付费 · 官方余额", "Kimi 中国区账户", Region.DOMESTIC,
            BillingMode.PAY_AS_YOU_GO),
    KIMI_INTL("Kimi（国际区）", "#7C6CEC", "https://api.kimi.ai",
            "填 Kimi 国际区 API Key（platform.kimi.ai 获取）。与国内 Key 相互独立，官方余额接口返回现金余额与代金券。",
            "按量付费 · 官方余额", "Kimi 国际区账户", Region.OVERSEAS,
            BillingMode.PAY_AS_YOU_GO),
    SILICONFLOW("硅基流动 SiliconFlow", "#00B8A9", "https://api.siliconflow.cn",
            "官方未提供公开可长期使用的余额查询接口，本入口暂不可用。",
            "按量付费 · 官方余额", "硅基流动账户", Region.DOMESTIC,
            BillingMode.PAY_AS_YOU_GO),
    GLM("智谱 GLM", "#3B62FF", "https://open.bigmodel.cn",
            "同一厂商两种计费、Key 互不通用：①订阅套餐（Coding Plan，5 小时/周窗口额度）→ 填套餐专用 Key；②按量付费 → 填普通 Key，官方余额接口实时显示余额。国内 open.bigmodel.cn，海外 api.z.ai。",
            "双计费 · 套餐额度 / 按量余额", "GLM 账户", Region.DOMESTIC,
            BillingMode.AUTO, BillingMode.PAY_AS_YOU_GO, BillingMode.SUBSCRIPTION),
    MINIMAX("MiniMax 海螺（中国站）", "#9A5CFE", "https://www.minimaxi.com",
            "同一厂商两种计费、Key 互不通用：①Token Plan 订阅套餐 → 填套餐专用 Key，官方接口 GET /v1/token_plan/remains 显示各套餐窗口剩余额度；②按量付费 → 填普通 Key（钱包余额无公开接口，仅校验 Key 有效）。中国站 minimaxi.com，国际站 minimax.io。",
            "双计费 · 套餐额度 / 按量校验", "MiniMax 中国站账户", Region.DOMESTIC,
            BillingMode.AUTO, BillingMode.PAY_AS_YOU_GO, BillingMode.SUBSCRIPTION),
    MINIMAX_INTL("MiniMax 海螺（国际站）", "#9A5CFE", "https://www.minimax.io",
            "同一厂商两种计费、Key 互不通用：①Token Plan 订阅套餐 → 填套餐专用 Key，官方接口 GET /v1/token_plan/remains 显示各套餐窗口剩余额度；②按量付费 → 填普通 Key（钱包余额无公开接口，仅校验 Key 有效）。中国站 minimaxi.com，国际站 minimax.io。",
            "双计费 · 套餐额度 / 按量校验", "MiniMax 国际站账户", Region.OVERSEAS,
            BillingMode.AUTO, BillingMode.PAY_AS_YOU_GO, BillingMode.SUBSCRIPTION),
    /**
     * Kimi Code 是 Kimi 会员套餐中的开发者权益。API Key 在 Kimi Code 控制台创建，
     * 与登录设备共享会员额度；通过 {@code GET /coding/v1/usages} 查询 5 小时、月总额度和月 Code 额度，
     * 老会员另有周额度。这里只显示会员额度，不显示开放平台按量付费的现金余额。
     * 保留原枚举名以兼容旧配置；海外账号可在设置里把 Base URL 改为 https://api.kimi.ai。
     */
    KIMI_CODING("Kimi Code 会员套餐", "#6C5CE7", "https://api.kimi.com",
            "填 Kimi Code 控制台创建的 API Key（www.kimi.com/code/console → API Key 管理）。只查会员套餐额度（5 小时、月总额度、月 Code 额度，老会员另有周额度），不是现金余额；与开放平台「Kimi 月之暗面」的 Key 不通用。国内默认地址 api.kimi.com，海外把 Base URL 改为 api.kimi.ai。",
            "订阅套餐 · 会员额度", "Kimi Code 会员账户", Region.DOMESTIC,
            BillingMode.SUBSCRIPTION),
    /**
     * @deprecated 已移除：官方 {@code GET /api/v1/models/limits} 只返回模型限流配额（RPM/TPM），
     * 既不是余额也不是套餐额度；而模型 API Key 无法查询余额（账户余额需阿里云 AccessKey 走
     * BSS OpenAPI），免费额度与用量统计只有百炼 CLI / 控制台可见。入口已从 UI 移除，
     * 旧配置会在启动时迁移到 {@link #BAILIAN_ACCOUNT}（账户余额与账单）。
     */
    @Deprecated
    BAILIAN("阿里百炼·模型配额", "#FF6A00", "https://dashscope.aliyuncs.com/",
            "该入口已移除：官方 /api/v1/models/limits 只返回模型限流配额（RPM/TPM），不是余额。账户余额请改用「阿里云百炼·账户余额与账单」入口（需阿里云 AccessKey ID/Secret）。",
            "模型限流配额（入口已移除）", "百炼配额账户", Region.DOMESTIC,
            BillingMode.PAY_AS_YOU_GO),
    BAILIAN_TOKENPLAN("阿里云百炼·Token Plan 额度", "#FF6A00", "https://modelstudio.cn-beijing.aliyuncs.com",
            "账号授权方式：填阿里云 AccessKey ID + AccessKey Secret（阿里云控制台右上角头像 → AccessKey 管理创建）。安全建议：创建 RAM 子账号，仅授权百炼只读权限（AliyunModelStudioReadOnlyAccess），勿用主账号密钥。官方 OpenAPI（ListSubscriptionSharedPackages / GetSubscriptionSeatDetails）返回 Token Plan 各订阅/共享包的 Credits 周期总额与剩余额度（含周期起止时间）；未订阅 Token Plan 时返回无数据。账户现金余额请用「阿里云百炼·账户余额」入口。",
            "订阅套餐 · Token Plan Credits", "百炼 Token Plan 账户", Region.DOMESTIC,
            BillingMode.SUBSCRIPTION),
    /**
     * 阿里云百炼·账户余额与账单（中国站）：经阿里云官方 SDK 调用 BssOpenApi
     * （QueryAccountBalance + QueryAccountBill），endpoint 为中国站 business.aliyuncs.com。
     * 凭证填中国站 AccessKey ID / AccessKey Secret；国际站账号请用 {@link #BAILIAN_ACCOUNT_INTL}。
     */
    BAILIAN_ACCOUNT("阿里云百炼·账户余额与账单（中国站）", "#FF6A00", "https://business.aliyuncs.com",
            "账号授权方式：填阿里云中国站 AccessKey ID + AccessKey Secret（阿里云控制台右上角头像 → AccessKey 管理创建）。安全建议：创建 RAM 子账号，仅授权财务只读权限（AliyunFinanceConsoleReadOnlyAccess），勿用主账号密钥。查询走中国站 BssOpenApi（business.aliyuncs.com）；国际站账号的 AccessKey 在中国站会报 InvalidAccessKeyId.NotFound（HTTP 404），请改用「阿里云百炼·账户余额与账单（国际站）」入口。工具经阿里云官方 SDK（BssOpenApi 2017-12-14）调用 QueryAccountBalance 与 QueryAccountBill，合并显示账户余额、可用现金、信控额度与当月账单费用明细。",
            "云账户余额 + 当月账单 · 官方 SDK", "阿里云账户（中国站）", Region.DOMESTIC,
            BillingMode.PAY_AS_YOU_GO),
    /**
     * 阿里云百炼·账户余额与账单（国际站）：同一套 BssOpenApi 接口，endpoint 为国际站
     * business.ap-southeast-1.aliyuncs.com（官方「服务接入点」文档：海外地域统一使用该地址）。
     * 国际站 AccessKey 与国内站 AccessKey 互不通用。
     */
    BAILIAN_ACCOUNT_INTL("阿里云百炼·账户余额与账单（国际站）", "#FF6A00",
            "https://business.ap-southeast-1.aliyuncs.com",
            "账号授权方式：填阿里云国际站（alibabacloud.com）AccessKey ID + AccessKey Secret（控制台右上角头像 → AccessKey 管理创建）。国际站 AccessKey 在中国站接口上会报 InvalidAccessKeyId.NotFound（HTTP 404），必须使用本入口。安全建议：创建 RAM 子账号，仅授权财务只读权限（AliyunFinanceConsoleReadOnlyAccess），勿用主账号密钥。查询走国际站 BssOpenApi（business.ap-southeast-1.aliyuncs.com），接口与中国站一致，返回账户余额、可用现金、信控额度与当月账单费用明细（币种随账号，如 USD）。",
            "云账户余额 + 当月账单 · 官方 SDK（国际站）", "阿里云账户（国际站）", Region.OVERSEAS,
            BillingMode.PAY_AS_YOU_GO),
    /** @deprecated 已合并进 {@link #BAILIAN_ACCOUNT}，仅保留枚举值兼容旧配置文件，UI 不再展示。 */
    @Deprecated
    BAILIAN_BILLING("阿里云百炼·官方账单", "#FF6A00", "https://business.aliyuncs.com",
            "账号授权方式：填阿里云 AccessKey ID + AccessKey Secret（阿里云控制台右上角头像 → AccessKey 管理创建）。安全建议：创建 RAM 子账号，仅授权财务只读权限（AliyunFinanceConsoleReadOnlyAccess），勿用主账号密钥。工具调用官方账单接口查询当月费用与产品明细（含百炼计费项）。",
            "云账单 · 当月费用", "阿里云账单账户", Region.DOMESTIC,
            BillingMode.PAY_AS_YOU_GO),
    /** @deprecated 已合并进 {@link #BAILIAN_ACCOUNT}，仅保留枚举值兼容旧配置文件，UI 不再展示。 */
    @Deprecated
    QWEN_ACCOUNT("阿里云百炼·账户余额", "#FF6A00", "https://business.aliyuncs.com",
            "账号授权方式：填阿里云 AccessKey ID + AccessKey Secret（阿里云控制台右上角头像 → AccessKey 管理创建）。安全建议：创建 RAM 子账号，仅授权财务只读权限（AliyunFinanceConsoleReadOnlyAccess），勿用主账号密钥。官方接口返回可用余额、可用现金、信控额度。",
            "云账户余额 · 官方接口", "阿里云账户", Region.DOMESTIC,
            BillingMode.PAY_AS_YOU_GO),
    VOLCENGINE("火山方舟", "#3370FF", "https://billing.volcengineapi.com",
            "账号授权方式：填火山引擎 AccessKey ID + Secret Access Key（火山引擎控制台右上角头像 → API 访问密钥创建）。安全建议：子账号仅授权 BillingCenterReadOnlyAccess 只读权限。官方接口返回可用余额、现金余额、欠费、冻结、信控额度。",
            "云账户余额 · 官方接口", "火山引擎账户", Region.DOMESTIC,
            BillingMode.PAY_AS_YOU_GO),
    TENCENT("腾讯混元", "#006EFF", "https://billing.tencentcloudapi.com",
            "账号授权方式：填腾讯云 SecretId + SecretKey（腾讯云控制台 → 访问管理 → API 密钥管理创建，SecretId 形如 AKID…）。安全建议：CAM 子用户仅自定义授权单接口 finance:DescribeAccountBalance（最小权限），勿用主账号密钥。官方接口返回可用余额、现金余额、信用额度、冻结金额、欠费。",
            "云账户余额 · 官方接口", "腾讯云账户", Region.DOMESTIC,
            BillingMode.PAY_AS_YOU_GO),
    BAIDU("百度千帆", "#2932E1", "https://billing.baidubce.com",
            "账号授权方式：填百度智能云 Access Key ID + Secret Access Key（百度智能云控制台 → 安全认证 → 访问密钥 AK/SK 创建）。安全建议：子账号仅授权财务只读权限（BCE_FINANCE_READ），无需账单权限。官方接口返回现金余额（元）。",
            "云账户余额 · 官方接口", "百度智能云账户", Region.DOMESTIC,
            BillingMode.PAY_AS_YOU_GO),
    STEPFUN("阶跃星辰 StepFun", "#2E6BE6", "https://api.stepfun.com",
            "填阶跃星辰 API Key（platform.stepfun.com → API Keys 创建）。官方余额接口 GET /v1/accounts 返回可用余额、充值金额与赠送金额。",
            "按量付费 · 官方余额", "StepFun 账户", Region.DOMESTIC,
            BillingMode.PAY_AS_YOU_GO),
    QODER_CN("Qoder（国内站）", "#3B82F6", "https://openapi.qoder.com.cn",
            "账号授权方式：填 Qoder PAT（个人访问令牌，在 qoder.com.cn/account/integrations 创建）。工具先兑换 Job Token，再调用官方额度接口 GET /api/v2/quota/usage，返回剩余 Credits、已用与当前套餐。如需查询组织用量：附加参数填 org_id=xxx，自动展示组织资源包额度。",
            "订阅套餐 · Credits 余额", "Qoder 国内站账户", Region.DOMESTIC,
            BillingMode.SUBSCRIPTION),
    QODER_INTL("Qoder（国际站）", "#3B82F6", "https://openapi.qoder.sh",
            "账号授权方式：填 Qoder 国际站 PAT（qoder.com → Settings → Personal Access Tokens 创建，前缀 pt-）。工具先兑换 Job Token，再调用官方额度接口 GET /api/v2/quota/usage，返回剩余 Credits、已用与当前套餐。如需查询组织用量：附加参数填 org_id=xxx，自动展示组织资源包额度。",
            "订阅套餐 · Credits 余额（国际站）", "Qoder 国际站账户", Region.OVERSEAS,
            BillingMode.SUBSCRIPTION),
    XIAOMI("小米 MiMo", "#FF6900", "https://api.xiaomimimo.com/v1",
            "官方未开放余额/额度查询接口，仅能校验 Key 有效，本入口暂不可用。",
            "双计费 · 均 Key 校验（无公开余额接口）", "小米 MiMo 账户", Region.DOMESTIC,
            BillingMode.PAY_AS_YOU_GO, BillingMode.SUBSCRIPTION),
    UNISOUND("云知声 Unisound", "#1470C8", "https://maas-api.unisound.com/v1",
            "官方未开放余额/额度查询接口，仅能校验 Key 有效，本入口暂不可用。",
            "双计费 · 均 Key 校验（无公开余额接口）", "云知声 MaaS 账户", Region.DOMESTIC,
            BillingMode.PAY_AS_YOU_GO, BillingMode.SUBSCRIPTION),
    LONGCAT("LongCat 龙猫", "#FF6B35", "https://api.longcat.chat/openai/v1",
            "官方未开放余额/额度查询接口，仅能校验 Key 有效。",
            "按量付费 + Token Pack · 仅 Key 校验", "LongCat 开放平台", Region.DOMESTIC,
            BillingMode.PAY_AS_YOU_GO, BillingMode.SUBSCRIPTION),
    MODELSCOPE("魔塔社区 ModelScope", "#FF6A00", "https://api-inference.modelscope.cn/v1",
            "填 ModelScope 平台访问令牌（modelscope.cn 控制台 → 访问令牌 生成，形如 ms-…）。工具调用官方「魔粒」余额接口 GET /openapi/v1/magicubes/balance 实时显示魔粒余额（总/可用/冻结）；若提示需完善个人信息，请到平台完成实名认证后再查询。",
            "免费额度 + 按量付费 · 魔粒余额", "魔塔社区", Region.DOMESTIC,
            BillingMode.PAY_AS_YOU_GO),

    // ===== 海外厂商 =====
    OPENAI("OpenAI（API Key）", "#10A37F", "https://api.openai.com",
            "填 OpenAI 模型调用 Key（platform.openai.com → API keys 创建）。该 Key 无费用/用量权限，仅校验有效性与速率配额；查费用/用量请改用「OpenAI（Admin Key）」入口。",
            "模型调用 · Key 校验", "OpenAI API Key 账户", Region.OVERSEAS,
            BillingMode.PAY_AS_YOU_GO),
    OPENAI_ADMIN("OpenAI（Admin Key）", "#10A37F", "https://api.openai.com",
            "填 OpenAI 组织管理员 Key（platform.openai.com → Settings → Organization → API keys 创建，需要 Owner/Admin 角色）。工具调用官方接口 GET /v1/organization/costs（项目/Key/产品多维费用）+ GET /v1/organization/usage/completions（用量）合并显示。",
            "费用 + 用量 · 组织接口", "OpenAI Admin 账户", Region.OVERSEAS,
            BillingMode.PAY_AS_YOU_GO),
    ANTHROPIC("Anthropic Claude", "#D97757", "https://api.anthropic.com",
            "填 Anthropic API Key（console.anthropic.com → API Keys 创建）。工具读取官方 API 响应头中的速率配额（5 分钟窗口）。",
            "按量付费 · 速率配额", "Claude 账户", Region.OVERSEAS,
            BillingMode.PAY_AS_YOU_GO),
    GEMINI("Google Gemini（API Key）", "#4285F4", "https://generativelanguage.googleapis.com/v1beta",
            "填 Google AI Studio API Key（aistudio.google.com → API keys 创建）。仅校验有效性；余额/预算请改用「Google Gemini（Cloud 账单）」入口。",
            "模型调用 · Key 校验", "Gemini 账户", Region.OVERSEAS,
            BillingMode.PAY_AS_YOU_GO),
    GEMINI_BILLING("Google Gemini（Cloud 账单）", "#4285F4", "https://billingbudgets.googleapis.com/v1",
            "浏览器 OAuth 授权：①需有 Google Cloud 项目并开通 Billing Budget API；②把 Base URL 补全为 …/v1/billingAccounts/{账单ID}（账单ID 在 Google Cloud 控制台 → 结算 → 账户管理查看，例 …/billingAccounts/0123-4567-8901）；③点击「通过 Google 浏览器授权」登录 Google 账号，自动填充 Access Token 与 Refresh Token，此后每次检查自动续期。旧方式仍兼容：仅填 gcloud auth print-access-token 的 Access Token（约 1 小时有效）。查询预算金额与花费。",
            "预算 · Google Cloud Billing", "Gemini Cloud 账单账户", Region.OVERSEAS,
            BillingMode.PAY_AS_YOU_GO),
    XAI("xAI / Grok", "#9AA0A6", "https://management-api.x.ai",
            "填 xAI Management API Key（console.x.ai → Billing → API Keys 创建，注意不是模型调用 Key）。组织级 Key 还须在「附加参数」填 team_id=xxx（团队 ID 在 console.x.ai 账户设置查看）。官方接口返回预付余额与变动记录。",
            "按量付费 · 预付余额", "Grok 账户", Region.OVERSEAS,
            BillingMode.PAY_AS_YOU_GO),
    MISTRAL("Mistral", "#F97316", "https://api.mistral.ai",
            "填 Mistral API Key（console.mistral.ai → API Keys 创建）。工具调用官方账单接口返回账户 Credits 余额、月度预算与本月花费（EUR，账单接口需 API Key 具备账单/Billing 权限）。",
            "按量付费 · 官方 Credits 余额", "Mistral 账户", Region.OVERSEAS,
            BillingMode.PAY_AS_YOU_GO),
    FIREWORKS("Fireworks AI", "#F97316", "https://api.fireworks.ai",
            "填 Fireworks AI API Key（app.fireworks.ai → Settings → API Keys 创建）。Fireworks 为按量后付费、无余额接口，本入口查询本月费用与用量。须在「附加参数」填 account_id=xxx（console.fireworks.ai 账户页，或 GET /v1/accounts?readMask=name 后取 accounts/ 后的部分）。官方接口 GET /v1/accounts/{id}/billing/summary 与 /billingUsage。",
            "按量付费 · 费用+用量", "Fireworks 账户", Region.OVERSEAS,
            BillingMode.PAY_AS_YOU_GO),

    // ===== 第三方（托管平台 / 网关） =====
    ONEAPI("OneAPI / NewAPI 网关", "#F59E0B", "",
            "填你的网关令牌（OneAPI/NewAPI 管理后台 → 令牌 → 创建令牌）。查询剩余配额。无官方默认域名，Base URL 必填你的网关地址。",
            "网关配额 · 剩余额度", "我的 API 网关", Region.GATEWAY,
            BillingMode.PAY_AS_YOU_GO),
    OPENROUTER("OpenRouter", "#6466E9", "https://openrouter.ai/api",
            "填 OpenRouter API Key（openrouter.ai → Keys 创建）。显示官方 Key 配额（limit/usage）与账户 Credits 余额。",
            "按量付费 · Key 配额 + Credits", "OpenRouter 账户", Region.GATEWAY,
            BillingMode.PAY_AS_YOU_GO),
    /**
     * OpenCode Go 订阅套餐（Go / Go Plus / Go Teams 三个档位共用同一用量窗口接口）。
     * 注意：本入口仅适用于 OpenCode Go 系列订阅套餐，不适用于 OpenCode Console 的按量充值余额。
     * 枚举名保留 OPENCODE_GO 以兼容旧配置文件，展示名统一为「OpenCode 套餐」。
     */
    OPENCODE_GO("OpenCode 套餐", "#0EA5E9", "https://opencode.ai",
            "填 OpenCode Go / Go Plus / Go Teams 订阅套餐 API Key（opencode.ai → Console 订阅）。官方接口查询 5 小时/每周/每月用量窗口的剩余百分比和重置时间。OpenCode Console 按量充值余额不适用本接口。",
            "订阅套餐 · 用量窗口", "OpenCode 订阅账户", Region.GATEWAY,
            BillingMode.SUBSCRIPTION),
    COMMANDCODE("CommandCode", "#8B5CF6", "https://api.commandcode.ai",
            "填 CommandCode API 密钥（在 commandcode.ai 控制台创建）。官方接口查询信用额度和订阅信息。",
            "信用额度 · 订阅状态", "CommandCode", Region.GATEWAY,
            BillingMode.PAY_AS_YOU_GO),
    TOAPIS("ToAPIs", "#10B981", "https://toapis.cn",
            "填 ToAPIs API 令牌（toapis.cn 控制台 → API 密钥）。官方接口查询令牌余额（GET /v1/balance）与账户整体余额（GET /v1/user/balance）：剩余/已用余额、剩余/已用积分与换算比例（1 USD = 200 Credits）；不限额令牌显示「不限量套餐」。国内站默认地址 https://toapis.cn。",
            "网关额度 · 余额与积分", "ToAPIs", Region.GATEWAY,
            BillingMode.PAY_AS_YOU_GO),
    ZENMUX("ZenMux", "#F59E0B", "https://zenmux.ai",
            "填 ZenMux 平台 API Key（ZenMux 控制台 → 平台/管理 创建 Management API Key；PAYG Key 或订阅套餐 Key 无法查询额度）。默认地址 https://zenmux.ai。",
            "网关配额 · 剩余额度", "ZenMux", Region.GATEWAY,
            BillingMode.PAY_AS_YOU_GO),
    NOVITA("Novita AI", "#7C3AED", "https://api.novita.ai",
            "填 Novita AI API Key（novita.ai 控制台 → API Keys 创建）。官方余额接口 GET /openapi/v1/billing/balance/detail 返回可用余额、充值余额、信用额度、待扣款项与未付账单（单位 1/10000 USD）。",
            "按量付费 · 官方余额", "Novita AI 账户", Region.GATEWAY,
            BillingMode.PAY_AS_YOU_GO),
    FAL("fal.ai", "#7B3FE4", "https://api.fal.ai",
            "填 fal.ai API Key（fal.ai 控制台创建，需带 READONLY/BILLING 预置权限或含 billing:usage:read 权限）。官方账户账单接口 GET /v1/account/billing?expand=credits 返回当前可用余额与币种。",
            "按量付费 · 官方余额", "fal.ai 账户", Region.GATEWAY,
            BillingMode.PAY_AS_YOU_GO),
    HYPERBOLIC("Hyperbolic", "#6366F1", "https://api.hyperbolic.xyz",
            "填 Hyperbolic API Key（hyperbolic.xyz 控制台 → API Keys 创建）。官方余额接口 GET /v2/customer/balance 返回账户信用余额（单位美分，÷100 = USD）与最大透支额度。",
            "按量付费 · 官方余额", "Hyperbolic 账户", Region.GATEWAY,
            BillingMode.PAY_AS_YOU_GO),
    VAST("Vast.ai", "#2563EB", "https://console.vast.ai",
            "填 Vast.ai API Key（console.vast.ai → Keys 页面创建，建议使用仅含 user_read 权限的 scoped key）。官方接口 GET /api/v0/users/current/ 返回账户信用余额（USD）、邮箱与用户 ID。",
            "预付费 · 官方余额", "Vast.ai 账户", Region.GATEWAY,
            BillingMode.PAY_AS_YOU_GO);

    /** 选型弹窗的分区：国内 / 海外 / 第三方。 */
    public enum Region {
        DOMESTIC("国内厂商"),
        OVERSEAS("海外厂商"),
        GATEWAY("第三方");

        private final String label;

        Region(String label) {
            this.label = label;
        }

        public String getLabel() {
            return I18n.t(label);
        }
    }

    private final String displayName;
    private final String brandColor;
    private final String defaultBaseUrl;
    private final String description;
    private final String billingModeLabel;
    private final String namePrompt;
    private final Region region;
    private final BillingMode[] supportedBillingModes;
    private final BillingMode defaultBillingMode;

    ProviderId(String displayName, String brandColor, String defaultBaseUrl,
               String description, String billingModeLabel, String namePrompt, Region region,
               BillingMode... supportedBillingModes) {
        this.displayName = displayName;
        this.brandColor = brandColor;
        this.defaultBaseUrl = defaultBaseUrl;
        this.description = description;
        this.billingModeLabel = billingModeLabel;
        this.namePrompt = namePrompt;
        this.region = region;
        this.supportedBillingModes = supportedBillingModes.length == 0
                ? new BillingMode[]{BillingMode.PAY_AS_YOU_GO}
                : supportedBillingModes;
        BillingMode def = null;
        for (BillingMode m : this.supportedBillingModes) {
            if (m == BillingMode.AUTO) {
                def = BillingMode.AUTO;
                break;
            }
        }
        this.defaultBillingMode = def != null ? def : this.supportedBillingModes[0];
    }

    public String getDisplayName() {
        return I18n.t(displayName);
    }

    public String getBrandColor() {
        return brandColor;
    }

    /**
     * 该服务的默认 Base URL；为空的（OneAPI/百炼）表示无官方通用域名，必须手动填写。
     */
    public String getDefaultBaseUrl() {
        return defaultBaseUrl;
    }

    /** 是否有官方默认 Base URL（空默认值的服务必须填写）。 */
    public boolean hasDefaultBaseUrl() {
        return defaultBaseUrl != null && !defaultBaseUrl.isBlank();
    }

    public String getDescription() {
        return I18n.t(description);
    }

    /** 计费形式说明（按量付费 / 订阅配额 / 网关额度 / 双计费），随服务固定标注 */
    public String getBillingModeLabel() {
        return I18n.t(billingModeLabel);
    }

    /** 账户名称输入框的示例提示（随服务切换，避免误导） */
    public String getNamePrompt() {
        return I18n.t(namePrompt);
    }

    /**
     * 凭证字段 1 的显示标签。云签名厂商使用官方参数名并带厂商前缀（阿里云 AccessKey ID /
     * 腾讯云 SecretId 等），避免用户把云凭证误填成模型调用 Key；Gemini 云账单填 OAuth 令牌。
     */
    public String getKeyFieldLabel() {
        return switch (this) {
            case BAILIAN_ACCOUNT, BAILIAN_ACCOUNT_INTL, BAILIAN_BILLING, QWEN_ACCOUNT, BAILIAN_TOKENPLAN ->
                    I18n.t("阿里云 AccessKey ID");
            case VOLCENGINE -> I18n.t("火山引擎 AccessKey ID");
            case TENCENT -> I18n.t("腾讯云 SecretId");
            case BAIDU -> I18n.t("百度智能云 Access Key ID");
            case GEMINI_BILLING -> I18n.t("Access Token");
            default -> I18n.t("API Key");
        };
    }

    /** 凭证字段 2 的显示标签（云签名厂商的 Secret 官方参数名，默认 "Secret"）。 */
    public String getSecretFieldLabel() {
        return switch (this) {
            case BAILIAN_ACCOUNT, BAILIAN_ACCOUNT_INTL, BAILIAN_BILLING, QWEN_ACCOUNT, BAILIAN_TOKENPLAN ->
                    I18n.t("阿里云 AccessKey Secret");
            case VOLCENGINE -> I18n.t("火山引擎 Secret Access Key");
            case TENCENT -> I18n.t("腾讯云 SecretKey");
            case BAIDU -> I18n.t("百度智能云 Secret Access Key");
            case GEMINI_BILLING -> I18n.t("Refresh Token");
            default -> I18n.t("Secret");
        };
    }

    /** 凭证字段 1 的输入占位提示：官方参数名示例 + 获取位置（掩码框内灰字）。 */
    public String getKeyPrompt() {
        return switch (this) {
            case BAILIAN_ACCOUNT, BAILIAN_ACCOUNT_INTL, BAILIAN_BILLING, QWEN_ACCOUNT, BAILIAN_TOKENPLAN ->
                    I18n.t("LTAI…（阿里云控制台右上角头像 → AccessKey 管理；推荐用 RAM 只读子账号密钥）");
            case VOLCENGINE ->
                    I18n.t("AKLT…（火山引擎控制台右上角头像 → API 访问密钥）");
            case TENCENT ->
                    I18n.t("AKID…（腾讯云控制台 → 访问管理 → API 密钥管理）");
            case BAIDU ->
                    I18n.t("b8b4…（百度智能云控制台 → 安全认证 → 访问密钥 AK/SK）");
            case GEMINI_BILLING ->
                    I18n.t("访问令牌（可点击「通过 Google 浏览器授权」获取，或手动 gcloud auth print-access-token）");
            case XAI ->
                    I18n.t("（console.x.ai → Billing → API Keys 创建，注意不是模型调用 Key）");
            case FIREWORKS ->
                    I18n.t("（app.fireworks.ai → Settings → API Keys 创建，须在「附加参数」填 account_id=xxx）");
            case ZENMUX ->
                    I18n.t("（ZenMux 控制台 → 平台/管理 创建 Management API Key，不是 PAYG Key 或订阅 Key）");
            case COMMANDCODE ->
                    I18n.t("（commandcode.ai 控制台创建 API 密钥）");
            case MODELSCOPE ->
                    I18n.t("ms-…（modelscope.cn 控制台 → 访问令牌 生成）");
            case NOVITA ->
                    I18n.t("（novita.ai 控制台 → API Keys 创建，Bearer 认证）");
            case FAL ->
                    I18n.t("（fal.ai 控制台创建带 READONLY/BILLING 权限的 API Key）");
            case HYPERBOLIC ->
                    I18n.t("（hyperbolic.xyz 控制台 → API Keys 创建，Bearer 认证）");
            case VAST ->
                    I18n.t("（console.vast.ai → Keys 页面创建，建议 scoped key 仅含 user_read 权限）");
            default -> I18n.t("sk-…（仅保存在本机）");
        };
    }

    /** 凭证字段 2（Secret）的输入占位提示；非双凭证厂商返回 null（该行不显示）。 */
    public String getSecretPrompt() {
        return switch (this) {
            case BAILIAN_ACCOUNT, BAILIAN_ACCOUNT_INTL, BAILIAN_BILLING, QWEN_ACCOUNT, BAILIAN_TOKENPLAN ->
                    I18n.t("与上方 AccessKey ID 配对的 AccessKey Secret（创建时仅完整显示一次，妥善保存）");
            case VOLCENGINE ->
                    I18n.t("与上方 AccessKey ID 配对的 Secret Access Key");
            case TENCENT ->
                    I18n.t("与上方 SecretId 配对的 SecretKey");
            case BAIDU ->
                    I18n.t("与上方 Access Key ID 配对的 Secret Access Key");
            case GEMINI_BILLING ->
                    I18n.t("刷新令牌（浏览器授权后自动填充，用于自动续期）");
            default -> null;
        };
    }

    /** 选型弹窗分区（国内 / 海外 / 第三方）。 */
    public Region getRegion() {
        return region;
    }

    /** 该厂商支持的计费形态列表（长度 > 1 表示同一厂商存在多种计费方式）。 */
    public BillingMode[] getSupportedBillingModes() {
        return supportedBillingModes.clone();
    }

    /** 该厂商默认计费形态：双计费厂商默认自动识别，单一计费厂商为其唯一方式。 */
    public BillingMode getDefaultBillingMode() {
        return defaultBillingMode;
    }

    /** 是否存在多种计费方式（按量付费 + 订阅套餐并存且 Key 独立）。 */
    public boolean hasDualBilling() {
        return supportedBillingModes.length > 1;
    }

    /** 该入口是否已在 UI 隐藏（被合并进新入口；保留枚举仅用于兼容旧配置反序列化）。 */
    @SuppressWarnings("deprecation")
    public boolean isHidden() {
        return this == BAILIAN || this == BAILIAN_BILLING || this == QWEN_ACCOUNT;
    }

    /**
     * 该厂商可查询的能力维度（5 种 Adapter 能力）。依据各家官方/实测接口能力声明：
     * <ul>
     *   <li>DeepSeek：balance ✓</li>
     *   <li>Kimi（中国/国际）：balance ✓</li>
     *   <li>OpenAI（Admin Key）：cost ✓ usage ✓ spendLimit ✓</li>
     *   <li>Anthropic：cost ✓ usage ✓（用量来自 usage 响应，费用估算）</li>
     *   <li>Gemini：billing ✓ quota ✓（Google Cloud Billing/Budget）</li>
     *   <li>阿里云百炼：cloudBilling ✓ quota ✓（阿里云官方账单 + 模型配额）</li>
     *   <li>GLM：localUsage ✓（套餐本地用量窗口）</li>
     *   <li>MiniMax：localUsage ✓（Token Plan 本地用量窗口）</li>
     * </ul>
     */
    public java.util.EnumSet<ProviderCapability> capabilities() {
        return switch (this) {
            case DEEPSEEK -> ProviderCapability.set(ProviderCapability.BALANCE);
            case MOONSHOT -> ProviderCapability.set(ProviderCapability.BALANCE);
            case KIMI_INTL -> ProviderCapability.set(ProviderCapability.BALANCE);
            case SILICONFLOW -> ProviderCapability.set(ProviderCapability.BALANCE);
            case STEPFUN -> ProviderCapability.set(ProviderCapability.BALANCE);
            case QODER_CN, QODER_INTL -> ProviderCapability.set(ProviderCapability.QUOTA);
            case OPENAI -> ProviderCapability.set();
            case OPENAI_ADMIN -> ProviderCapability.set(
                    ProviderCapability.COST, ProviderCapability.USAGE);
            case ANTHROPIC -> ProviderCapability.set(
                    ProviderCapability.COST, ProviderCapability.USAGE);
            case GEMINI -> ProviderCapability.set();
            case GEMINI_BILLING -> ProviderCapability.set(ProviderCapability.COST);
            // BAILIAN（模型限流配额）入口已移除：仅保留枚举值兼容旧配置反序列化，无可用能力
            case BAILIAN -> ProviderCapability.set();
            case BAILIAN_TOKENPLAN -> ProviderCapability.set(
                    ProviderCapability.BALANCE, ProviderCapability.QUOTA);
            case BAILIAN_ACCOUNT, BAILIAN_ACCOUNT_INTL -> ProviderCapability.set(
                    ProviderCapability.BALANCE, ProviderCapability.COST);
            case BAILIAN_BILLING -> ProviderCapability.set(ProviderCapability.COST);
            case QWEN_ACCOUNT -> ProviderCapability.set(ProviderCapability.BALANCE);
            case VOLCENGINE -> ProviderCapability.set(ProviderCapability.BALANCE);
            case TENCENT -> ProviderCapability.set(ProviderCapability.BALANCE);
            case BAIDU -> ProviderCapability.set(ProviderCapability.BALANCE);
            case XAI -> ProviderCapability.set(ProviderCapability.BALANCE);
            case MISTRAL -> ProviderCapability.set(
                    ProviderCapability.BALANCE, ProviderCapability.COST, ProviderCapability.SPEND_LIMIT);
            case FIREWORKS -> ProviderCapability.set(
                    ProviderCapability.COST, ProviderCapability.USAGE);
            case NOVITA, FAL, HYPERBOLIC, VAST -> ProviderCapability.set(ProviderCapability.BALANCE);
            case GLM -> ProviderCapability.set(ProviderCapability.USAGE, ProviderCapability.QUOTA);
            case MINIMAX -> ProviderCapability.set(ProviderCapability.USAGE, ProviderCapability.QUOTA);
            case MINIMAX_INTL -> ProviderCapability.set(ProviderCapability.USAGE, ProviderCapability.QUOTA);
            case KIMI_CODING -> ProviderCapability.set(ProviderCapability.QUOTA);
            case ONEAPI -> ProviderCapability.set(ProviderCapability.QUOTA);
            case OPENROUTER -> ProviderCapability.set(ProviderCapability.BALANCE, ProviderCapability.QUOTA);
            case OPENCODE_GO, COMMANDCODE, TOAPIS, ZENMUX -> ProviderCapability.set(ProviderCapability.QUOTA);
            case XIAOMI, UNISOUND, LONGCAT -> ProviderCapability.set();
            case MODELSCOPE -> ProviderCapability.set(ProviderCapability.BALANCE);
        };
    }
}
