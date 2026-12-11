package top.wkbin.taixu.harness.bot.market

import top.wkbin.taixu.core.model.bot.*

object GroupTeamTemplates {
    val all = listOf(
        GroupTeamTemplate("sansheng", "Three Departments & Six Ministries", "The Crown Prince coordinates; the Secretariat drafts, the Chancellery reviews, the Department of State Affairs dispatches the Six Ministries; revise after rejection, disputes go to the lead for a ruling.",
            listOf("taizi", "zhongshu", "menxia", "shangshu").map { TeamTemplateMember(it, "market.$it") } +
                listOf("libu-hr", "hubu", "libu", "bingbu", "xingbu", "gongbu").map { TeamTemplateMember(it, "market.$it", "shangshu") },
            "taizi", listOf(GroupReviewRule("plan-review", "Plan review and execution", "zhongshu", "menxia", "shangshu"))),
        GroupTeamTemplate("software", "Software Delivery Team", "Product drafts, testing reviews independently, dev lead coordinates frontend/backend delivery; docs belong to the dev lead.",
            listOf(TeamTemplateMember("chief", "market.writer", name = "Delivery lead", role = "Goal coordination and dispute rulings"), TeamTemplateMember("product", "market.product-manager"),
                TeamTemplateMember("review", "market.qa-engineer"), TeamTemplateMember("lead", "market.researcher", name = "R&D coordination", role = "Dev dispatch and delivery acceptance"),
                TeamTemplateMember("frontend", "market.frontend-engineer", "lead"),
                TeamTemplateMember("backend", "market.backend-engineer", "lead")),
            "chief", listOf(GroupReviewRule("delivery-review", "Delivery plan review", "product", "review", "lead"))),
    ).also { templates -> templates.forEach { it.validate() } }
}
