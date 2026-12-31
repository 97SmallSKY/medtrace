package com.example.data.local

object DrugCatalogSeed {
  val items: List<DrugCatalogEntity> =
    listOf(
      // 心血管与降压
      DrugCatalogEntity(genericName = "苯磺酸氨氯地平片", specification = "5 mg", formType = MedFormType.TABLET, packSize = 14, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "口服", searchKeywords = "amlodipine 氨氯地平 络活喜 降压"),
      DrugCatalogEntity(genericName = "硝苯地平控释片", specification = "30 mg", formType = MedFormType.TABLET, packSize = 7, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "整片吞服", searchKeywords = "拜新同 硝苯地平 降压"),
      DrugCatalogEntity(genericName = "缬沙坦胶囊", specification = "80 mg", formType = MedFormType.CAPSULE, packSize = 14, unit = "粒", defaultDailyDosage = 1.0, defaultMealNote = "口服", searchKeywords = "代文 缬沙坦 降压"),
      DrugCatalogEntity(genericName = "厄贝沙坦片", specification = "150 mg", formType = MedFormType.TABLET, packSize = 14, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "口服", searchKeywords = "安博维 厄贝沙坦 降压"),
      DrugCatalogEntity(genericName = "氯沙坦钾片", specification = "50 mg", formType = MedFormType.TABLET, packSize = 7, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "口服", searchKeywords = "科素亚 氯沙坦 降压"),
      DrugCatalogEntity(genericName = "替米沙坦片", specification = "40 mg", formType = MedFormType.TABLET, packSize = 14, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "口服", searchKeywords = "美卡素 替米沙坦 降压"),
      DrugCatalogEntity(genericName = "琥珀酸美托洛尔缓释片", specification = "47.5 mg", formType = MedFormType.TABLET, packSize = 7, unit = "片", defaultDailyDosage = 0.5, defaultMealNote = "早饭后", searchKeywords = "倍他乐克 美托洛尔 心率 降压"),
      DrugCatalogEntity(genericName = "富马酸比索洛尔片", specification = "5 mg", formType = MedFormType.TABLET, packSize = 10, unit = "片", defaultDailyDosage = 0.5, defaultMealNote = "晨起口服", searchKeywords = "康忻 比索洛尔 心率"),
      DrugCatalogEntity(genericName = "沙库巴曲缬沙坦钠片", specification = "100 mg", formType = MedFormType.TABLET, packSize = 14, unit = "片", defaultDailyDosage = 2.0, defaultMealNote = "早晚各1片", searchKeywords = "诺欣妥 沙库巴曲 心衰 降压"),
      DrugCatalogEntity(genericName = "氢氯噻嗪片", specification = "25 mg", formType = MedFormType.TABLET, packSize = 100, unit = "片", defaultDailyDosage = 0.5, defaultMealNote = "晨服", searchKeywords = "利尿 氢氯噻嗪"),
      // 调脂与抗血小板
      DrugCatalogEntity(genericName = "阿托伐他汀钙片", specification = "20 mg", formType = MedFormType.TABLET, packSize = 7, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "睡前口服", searchKeywords = "立普妥 阿托伐他汀 他汀 降脂"),
      DrugCatalogEntity(genericName = "阿托伐他汀钙片", specification = "10 mg", formType = MedFormType.TABLET, packSize = 14, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "睡前口服", searchKeywords = "阿托伐他汀 他汀 降脂"),
      DrugCatalogEntity(genericName = "瑞舒伐他汀钙片", specification = "10 mg", formType = MedFormType.TABLET, packSize = 7, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "任意时间", searchKeywords = "可定 瑞舒伐他汀 降脂"),
      DrugCatalogEntity(genericName = "匹伐他汀钙片", specification = "2 mg", formType = MedFormType.TABLET, packSize = 7, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "晚饭后", searchKeywords = "匹伐他汀 降脂"),
      DrugCatalogEntity(genericName = "依折麦布片", specification = "10 mg", formType = MedFormType.TABLET, packSize = 10, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "口服", searchKeywords = "益适纯 依折麦布 降脂"),
      DrugCatalogEntity(genericName = "阿司匹林肠溶片", specification = "100 mg", formType = MedFormType.TABLET, packSize = 30, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "空腹整片吞服", searchKeywords = "拜阿司匹灵 阿司匹林 抗血小板"),
      DrugCatalogEntity(genericName = "硫酸氢氯吡格雷片", specification = "75 mg", formType = MedFormType.TABLET, packSize = 7, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "口服", searchKeywords = "波立维 氯吡格雷 抗血小板"),
      // 糖尿病与代谢
      DrugCatalogEntity(genericName = "盐酸二甲双胍缓释片", specification = "0.5 g", formType = MedFormType.TABLET, packSize = 30, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "随晚餐服用", searchKeywords = "格华止 二甲双胍 降糖"),
      DrugCatalogEntity(genericName = "达格列净片", specification = "10 mg", formType = MedFormType.TABLET, packSize = 14, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "晨服多饮水", searchKeywords = "安达唐 达格列净 降糖"),
      DrugCatalogEntity(genericName = "恩格列净片", specification = "10 mg", formType = MedFormType.TABLET, packSize = 10, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "晨服", searchKeywords = "欧唐静 恩格列净 降糖"),
      DrugCatalogEntity(genericName = "阿卡波糖片", specification = "50 mg", formType = MedFormType.TABLET, packSize = 30, unit = "片", defaultDailyDosage = 3.0, defaultMealNote = "餐前即刻嚼服", searchKeywords = "拜唐苹 阿卡波糖 降糖"),
      DrugCatalogEntity(genericName = "格列美脲片", specification = "2 mg", formType = MedFormType.TABLET, packSize = 15, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "早餐前", searchKeywords = "亚莫利 格列美脲 降糖"),
      DrugCatalogEntity(genericName = "磷酸西格列汀片", specification = "100 mg", formType = MedFormType.TABLET, packSize = 7, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "口服", searchKeywords = "捷诺维 西格列汀 降糖"),
      // 甲状腺 / 痛风 / 骨科
      DrugCatalogEntity(genericName = "左甲状腺素钠片", specification = "50 μg", formType = MedFormType.TABLET, packSize = 50, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "早餐前30分钟空腹", searchKeywords = "优甲乐 左甲状腺素 甲减"),
      DrugCatalogEntity(genericName = "非布司他片", specification = "40 mg", formType = MedFormType.TABLET, packSize = 14, unit = "片", defaultDailyDosage = 0.5, defaultMealNote = "口服", searchKeywords = "非布司他 痛风 尿酸"),
      DrugCatalogEntity(genericName = "别嘌醇片", specification = "100 mg", formType = MedFormType.TABLET, packSize = 20, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "饭后口服", searchKeywords = "别嘌醇 痛风 尿酸"),
      DrugCatalogEntity(genericName = "碳酸钙D3片", specification = "600 mg", formType = MedFormType.TABLET, packSize = 60, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "随餐或饭后", searchKeywords = "钙尔奇 钙片 维生素D"),
      // 消化系统
      DrugCatalogEntity(genericName = "奥美拉唑肠溶胶囊", specification = "20 mg", formType = MedFormType.CAPSULE, packSize = 14, unit = "粒", defaultDailyDosage = 1.0, defaultMealNote = "餐前整粒吞服", searchKeywords = "洛赛克 奥美拉唑 胃药"),
      DrugCatalogEntity(genericName = "雷贝拉唑钠肠溶片", specification = "10 mg", formType = MedFormType.TABLET, packSize = 14, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "早餐前", searchKeywords = "波利特 雷贝拉唑 胃药"),
      DrugCatalogEntity(genericName = "铝碳酸镁咀嚼片", specification = "0.5 g", formType = MedFormType.TABLET, packSize = 20, unit = "片", defaultDailyDosage = 2.0, defaultMealNote = "餐后1-2小时嚼服", searchKeywords = "达喜 铝碳酸镁 胃酸"),
      DrugCatalogEntity(genericName = "蒙脱石散", specification = "3 g", formType = MedFormType.PILL, packSize = 10, unit = "袋", defaultDailyDosage = 3.0, defaultMealNote = "温水冲服", searchKeywords = "思密达 蒙脱石散 止泻"),
      // 呼吸 / 过敏 / 神经 / 解热镇痛
      DrugCatalogEntity(genericName = "布洛芬缓释胶囊", specification = "0.3 g", formType = MedFormType.CAPSULE, packSize = 20, unit = "粒", defaultDailyDosage = 2.0, defaultMealNote = "必要时饭后服", searchKeywords = "芬必得 布洛芬 止痛 退烧"),
      DrugCatalogEntity(genericName = "对乙酰氨基酚片", specification = "0.5 g", formType = MedFormType.TABLET, packSize = 20, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "必要时口服", searchKeywords = "泰诺林 扑热息痛 退烧 止痛"),
      DrugCatalogEntity(genericName = "氯雷他定片", specification = "10 mg", formType = MedFormType.TABLET, packSize = 12, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "口服", searchKeywords = "开瑞坦 氯雷他定 过敏"),
      DrugCatalogEntity(genericName = "盐酸西替利嗪片", specification = "10 mg", formType = MedFormType.TABLET, packSize = 12, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "晚间口服", searchKeywords = "仙特明 西替利嗪 过敏"),
      DrugCatalogEntity(genericName = "孟鲁司特钠片", specification = "10 mg", formType = MedFormType.TABLET, packSize = 7, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "睡前口服", searchKeywords = "顺尔宁 孟鲁司特 哮喘 鼻炎"),
      DrugCatalogEntity(genericName = "甲钴胺片", specification = "0.5 mg", formType = MedFormType.TABLET, packSize = 20, unit = "片", defaultDailyDosage = 3.0, defaultMealNote = "饭后口服", searchKeywords = "弥可保 甲钴胺 维生素B12"),
      DrugCatalogEntity(genericName = "维生素B1片", specification = "10 mg", formType = MedFormType.TABLET, packSize = 100, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "口服", searchKeywords = "维生素B1"),
      DrugCatalogEntity(genericName = "叶酸片", specification = "5 mg", formType = MedFormType.TABLET, packSize = 100, unit = "片", defaultDailyDosage = 1.0, defaultMealNote = "口服", searchKeywords = "叶酸"),
      DrugCatalogEntity(genericName = "连花清瘟胶囊", specification = "0.35 g", formType = MedFormType.CAPSULE, packSize = 24, unit = "粒", defaultDailyDosage = 12.0, defaultMealNote = "一次4粒每日3次", searchKeywords = "连花清瘟 感冒"),
    )
}
