package com.seekey.seekeyagenttoolkit.service;

import com.seekey.seekeyagenttoolkit.core.Config;
import com.seekey.seekeyagenttoolkit.core.Level;
import com.seekey.seekeyagenttoolkit.model.AcceptanceCriterion;
import com.seekey.seekeyagenttoolkit.model.Plan;
import com.seekey.seekeyagenttoolkit.model.PlanStep;

import java.util.ArrayList;
import java.util.List;

/**
 * 按 L1-L5 生成分级计划。每一步都给出动作、输入、交付物、所需证据与验收项；
 * 人工验收项只出现在末尾验收步骤，且必须由显式 humanDecisions 通过。
 */
public final class PlanFactory {
    private PlanFactory() {
    }

    public static Plan create(Config config, Level level, String title, List<String> extraAccept, List<String> humanAccept) {
        String principles = config.docs.principles;
        String goals = config.docs.goals;
        String architecture = config.docs.architecture;
        String research = config.docs.researchDir;
        String decisions = config.docs.decisionsDir;

        List<AcceptanceCriterion> taskAccept = new ArrayList<>();
        taskAccept.add(auto("", "任务「" + title + "」的交付物符合任务描述，且由通过校验的有效证据支持"));
        for (String text : extraAccept) {
            taskAccept.add(auto("", text));
        }
        List<String> humans = new ArrayList<>();
        boolean defaultHuman = level.atLeast(Level.parse(config.rules.humanAcceptanceFromLevel));
        if (defaultHuman) {
            humans.add("人工验收人确认交付物满足目标、护栏与任务验收范围");
        }
        humans.addAll(humanAccept);
        for (String text : humans) {
            taskAccept.add(new AcceptanceCriterion("", text, "human", true));
        }
        for (int i = 0; i < taskAccept.size(); i++) {
            taskAccept.get(i).id = "AC-" + (i + 1);
        }

        Plan plan = new Plan();
        plan.level = level.name();
        plan.rubric = rubric(level);
        List<PlanStep> steps = new ArrayList<>();
        switch (level) {
            case L1 -> {
                steps.add(step("S1", "实施并自检",
                        "完成任务「" + title + "」的最小必要变更，并做与变更直接相关的自检。",
                        List.of("阅读任务描述与相关文档，确认只修改必要文件。",
                                "实施最小变更，不触碰任务范围之外的内容。",
                                "运行与变更直接相关的验证，保存真实输出作为证据。"),
                        List.of(principles, goals, architecture),
                        List.of("任务要求的变更", "自检记录"),
                        List.of("变更说明与自检输出（command/test/file/note 证据）"),
                        auto("S1-A1", "变更已落地，且自检证据有效、未过期"),
                        auto("S1-A2", "变更范围与任务描述一致，证据能支持结论")));
                steps.add(finalStep(2, title, taskAccept, principles, goals, architecture, research, decisions));
            }
            case L2 -> {
                steps.add(step("S1", "定位与影响分析",
                        "定位与任务「" + title + "」相关的现有行为、文件和风险，形成简短实施方案。",
                        List.of("阅读任务描述、原则和目标，定位直接相关的文件。",
                                "写明当前行为、影响范围、实施步骤与回滚方式。",
                                "记录分析依据并保存为证据。"),
                        List.of(principles, goals, architecture),
                        List.of("定位与影响说明", "简短实施方案"),
                        List.of("分析记录（note/file 证据），说明现状、影响范围与风险"),
                        auto("S1-A1", "分析记录包含现状、影响范围、实施步骤与风险"),
                        auto("S1-A2", "方案与任务目标一致，证据有效")));
                steps.add(step("S2", "实施与验证",
                        "执行最小必要变更，并运行直接相关的验证。",
                        List.of("按方案实施变更，保持修改集中。",
                                "运行相关测试或检查命令，记录真实输出与退出码。",
                                "若验证失败，修复后重新取得通过证据，不得复用失败证据。"),
                        List.of(principles, goals, architecture),
                        List.of("实现变更", "验证输出"),
                        List.of("测试/检查命令的实际输出与退出码（command/test 证据）"),
                        auto("S2-A1", "变更完成且范围受控，说明与任务一致"),
                        auto("S2-A2", "相关验证实际通过，命令输出证据有效且退出码为 0")));
                steps.add(finalStep(3, title, taskAccept, principles, goals, architecture, research, decisions));
            }
            case L3 -> {
                steps.add(step("S1", "分析目标与影响",
                        "把任务「" + title + "」对齐到真实的目标与原则，说明影响范围和风险。",
                        List.of("阅读相关 G/P 条目与架构文档，确认任务目标与护栏。",
                                "列出受影响组件、文件、数据与兼容性风险。",
                                "记录分析结论并保存为证据。"),
                        List.of(principles, goals, architecture, research),
                        List.of("目标对齐与影响分析"),
                        List.of("分析记录（note/file 证据），引用真实 P/G 编号"),
                        auto("S1-A1", "分析覆盖目标对齐、影响范围与主要风险"),
                        auto("S1-A2", "分析显式引用真实 P/G 编号，且证据有效")));
                steps.add(step("S2", "研究与决策核对",
                        "识别关键假设与取舍；有不确定性时形成研究文档，必要时形成决策记录。",
                        List.of("列出关键假设、未知量与可证伪预测。",
                                "若存在不确定性，按 empirical-research 技能在 " + research + " 下形成或更新研究文档，结论四选一。",
                                "若涉及长期结构取舍，在 " + decisions + " 下记录 ADR；若无需研究与决策，写明理由。"),
                        List.of(principles, goals, research, decisions),
                        List.of("关键假设清单", "研究文档/决策记录或无需研究的理由"),
                        List.of("假设与取舍记录（note/file 证据），引用真实 P/G 或 R/ADR 编号"),
                        auto("S2-A1", "关键假设、取舍与证据已明确记录"),
                        auto("S2-A2", "引用的研究/原则/目标编号真实存在，证据有效")));
                steps.add(step("S3", "实施变更",
                        "按已确认的方案实施变更，保持修改集中、可审查。",
                        List.of("按方案修改代码或文档，不扩大范围。",
                                "同步更新必要的文档、配置与模板。",
                                "记录变更文件清单和关键差异说明。"),
                        List.of(principles, architecture),
                        List.of("实现变更", "变更说明"),
                        List.of("变更说明及自检输出（file/command/test/note 证据）"),
                        auto("S3-A1", "变更已落地且与方案一致"),
                        auto("S3-A2", "变更说明完整，自检证据有效")));
                steps.add(step("S4", "验证与回归",
                        "运行相关测试/检查并验证关键边界与回归风险。",
                        List.of("运行与变更直接相关的自动化测试或检查命令。",
                                "验证任务涉及的边界条件与失败路径。",
                                "保存实际命令输出与退出码；失败则修复并重跑。"),
                        List.of(principles, goals, architecture),
                        List.of("验证记录", "失败与修复记录（如有）"),
                        List.of("测试/检查命令实际输出与退出码（command/test 证据）"),
                        auto("S4-A1", "相关测试或检查实际通过，退出码为 0"),
                        auto("S4-A2", "关键边界或回归项已覆盖且有有效证据")));
                steps.add(finalStep(5, title, taskAccept, principles, goals, architecture, research, decisions));
            }
            case L4 -> {
                steps.add(step("S1", "基线与目标确认",
                        "确认任务「" + title + "」相关的目标、护栏、现状基线或明确的“待测”记录。",
                        List.of("读取目标与原则，确认护栏和验收边界。",
                                "测量可测量的现状基线并记录日期；无法测量时明确写“待测”，不得编造。",
                                "记录确认结果与证据。"),
                        List.of(principles, goals, architecture),
                        List.of("目标/护栏/基线确认记录"),
                        List.of("基线测量或待测说明（measurement/note 证据）"),
                        auto("S1-A1", "目标、护栏与范围已确认，基线有实测值或明确标为待测"),
                        auto("S1-A2", "确认记录与证据有效且未过期")));
                steps.add(step("S2", "实证研究与决策",
                        "用最低成本的可证伪实验检验关键假设，并记录结论与长期取舍。",
                        List.of("在 " + research + " 下创建或更新研究文档，写明假设、可证伪预测、最低成本实验、指标与证据。",
                                "执行实验并保存真实证据，结论四选一：adopt/adapt/reject/ask。",
                                "若形成长期取舍，在 " + decisions + " 下记录或更新 ADR。"),
                        List.of(principles, goals, research, decisions),
                        List.of("研究文档与证据", "决策记录（如适用）"),
                        List.of("研究文档、实验输出与证据文件；必要时 ADR"),
                        auto("S2-A1", "研究文档符合模板，结论为 adopt/adapt/reject/ask 之一并引用真实 P/G"),
                        auto("S2-A2", "实验证据真实有效；长期取舍已有 ADR 或明确说明无需 ADR")));
                steps.add(step("S3", "设计与方案评审",
                        "形成可实施、可验证、可回滚的设计，并完成方案评审。",
                        List.of("说明组件边界、接口、数据持久化与失败处理。",
                                "对照原则、目标与 ADR 检查设计一致性。",
                                "列出主要风险、回滚条件与验证计划。"),
                        List.of(principles, goals, architecture, decisions),
                        List.of("设计说明", "风险与回滚方案"),
                        List.of("设计/评审记录（file/note/review 证据）"),
                        auto("S3-A1", "设计覆盖组件、数据、失败路径与回滚"),
                        auto("S3-A2", "设计已对照原则/ADR 评审，风险已记录")));
                steps.add(step("S4", "分阶段实施",
                        "按可审查的小步实施变更，每步可单独验证。",
                        List.of("把变更拆成可审查的小步并逐步落地。",
                                "每步完成后做局部自检并记录。",
                                "发现与设计不一致时先更新设计/记录，再继续实施。"),
                        List.of(principles, architecture, decisions),
                        List.of("分阶段变更", "每步自检记录"),
                        List.of("变更清单与每阶段自检输出（file/command/test/note 证据）"),
                        auto("S4-A1", "变更按可审查小步完成，范围受控"),
                        auto("S4-A2", "每步自检说明与证据有效")));
                steps.add(step("S5", "集成验证",
                        "进行跨模块/端到端验证与回归检查。",
                        List.of("运行相关集成/端到端测试与检查命令。",
                                "验证跨模块接口、数据持久化与兼容性。",
                                "保存真实输出与退出码；失败则修复并重跑。"),
                        List.of(principles, goals, architecture),
                        List.of("集成验证记录", "回归结果"),
                        List.of("集成/端到端/回归命令实际输出与退出码"),
                        auto("S5-A1", "集成与端到端验证实际通过，退出码为 0"),
                        auto("S5-A2", "回归与兼容性检查有有效证据")));
                steps.add(step("S6", "独立审查",
                        "独立审查变更、证据与风险，区分已解决和可接受风险。",
                        List.of("审查变更范围、错误处理、安全边界与测试覆盖。",
                                "核对所有证据有效且能支持结论。",
                                "记录审查发现及处理结果，未解决高风险不得通过。"),
                        List.of(principles, goals, architecture, decisions),
                        List.of("审查记录", "问题处理清单"),
                        List.of("审查记录（review/file/note 证据）"),
                        auto("S6-A1", "审查记录覆盖范围、安全、错误处理与测试"),
                        auto("S6-A2", "审查发现已处理或明确记录为可接受风险")));
                steps.add(finalStep(7, title, taskAccept, principles, goals, architecture, research, decisions));
            }
            case L5 -> {
                steps.add(step("S1", "基线、护栏与范围确认",
                        "确认高风险任务「" + title + "」的目标、护栏、授权边界与现状基线。",
                        List.of("读取目标、原则与架构，逐条确认护栏和禁止事项。",
                                "实测基线或明确写“待测”，记录测量方式与日期。",
                                "确认变更范围、回滚责任人和人工验收负责人。"),
                        List.of(principles, goals, architecture),
                        List.of("范围与护栏确认记录", "基线记录"),
                        List.of("基线测量或待测说明，护栏与范围确认记录"),
                        auto("S1-A1", "目标、护栏、范围与责任边界已明确记录"),
                        auto("S1-A2", "基线有实测值或明确标为待测，证据有效")));
                steps.add(step("S2", "假设与最低成本实验",
                        "在大规模实施前用最低成本、可证伪的实验检验最危险假设。",
                        List.of("在 " + research + " 下创建研究文档，写明假设、可证伪预测、最低成本实验、指标与停止条件。",
                                "执行最小实验并保存真实证据；结论四选一：adopt/adapt/reject/ask。",
                                "若结论为 reject 或 ask，停止或转入人工决策，不进入后续实施。"),
                        List.of(principles, goals, research),
                        List.of("研究文档", "最小实验证据"),
                        List.of("实验命令输出/数据文件（command/test/measurement/file 证据）"),
                        auto("S2-A1", "研究文档包含假设、可证伪预测、最低成本实验与指标"),
                        auto("S2-A2", "结论为四选一，引用真实 P/G，实验证据有效")));
                steps.add(step("S3", "决策记录与方案评审",
                        "记录长期取舍并完成高风险方案评审。",
                        List.of("在 " + decisions + " 下记录 ADR：背景、决策、后果、被替代方案。",
                                "说明方案如何满足护栏，以及明确的否决条件。",
                                "记录评审意见与处理结果。"),
                        List.of(principles, goals, architecture, decisions, research),
                        List.of("ADR", "方案评审记录"),
                        List.of("ADR 文件与评审记录（file/review/note 证据）"),
                        auto("S3-A1", "ADR 已记录背景、决策、后果并引用真实 P/G"),
                        auto("S3-A2", "方案评审完成，否决条件与风险已明确")));
                steps.add(step("S4", "回滚与可观测设计",
                        "设计可回滚、可观测、可验证的实现方案。",
                        List.of("定义回滚触发条件、步骤与数据恢复方式。",
                                "定义日志、错误信息或指标，确保失败可定位。",
                                "列出验证矩阵，覆盖护栏与失效场景。"),
                        List.of(architecture, decisions),
                        List.of("回滚方案", "可观测与验证设计"),
                        List.of("回滚/可观测设计记录（file/note 证据）"),
                        auto("S4-A1", "回滚触发条件、步骤与数据恢复已定义"),
                        auto("S4-A2", "可观测性与验证矩阵覆盖关键失败场景")));
                steps.add(step("S5", "小步实施",
                        "按设计分小步实施，每步可独立审查、验证与回滚。",
                        List.of("按最小可回滚单元逐步实施。",
                                "每步执行局部自检并保存输出。",
                                "偏离设计时先更新 ADR/设计记录，再继续。"),
                        List.of(principles, architecture, decisions),
                        List.of("分步变更", "每步自检证据"),
                        List.of("每一步的变更说明与自检输出"),
                        auto("S5-A1", "变更按小步完成且每步可审查、可回滚"),
                        auto("S5-A2", "每步自检证据有效")));
                steps.add(step("S6", "端到端与回归验证",
                        "执行端到端、集成与回归验证，确认真实行为符合目标。",
                        List.of("运行相关端到端/集成/回归测试与检查命令。",
                                "覆盖正常路径、边界条件与兼容性。",
                                "保存实际命令输出与退出码；失败则修复并重跑。"),
                        List.of(principles, goals, architecture),
                        List.of("端到端验证记录", "回归结果"),
                        List.of("端到端与回归命令实际输出与退出码"),
                        auto("S6-A1", "端到端与集成验证实际通过，退出码为 0"),
                        auto("S6-A2", "边界与回归项有有效证据")));
                steps.add(step("S7", "护栏与失效场景验证",
                        "验证护栏未被破坏，并覆盖关键失效与回滚场景。",
                        List.of("逐条验证目标护栏。",
                                "模拟或检查关键失效场景与回滚路径。",
                                "记录结果；护栏被破坏时不得进入验收。"),
                        List.of(principles, goals, decisions),
                        List.of("护栏验证记录", "失效/回滚验证记录"),
                        List.of("护栏与失效场景验证输出（command/test/file/note 证据）"),
                        auto("S7-A1", "目标护栏逐条验证通过"),
                        auto("S7-A2", "失效场景与回滚路径已验证，证据有效")));
                steps.add(step("S8", "文档更新与复盘",
                        "同步架构、决策、研究与使用文档，并记录复盘结论。",
                        List.of("更新 " + architecture + "、决策记录、研究文档与必要说明。",
                                "记录本次变更的收益、代价、遗留风险与后续目标。",
                                "运行文档检查并保存输出。"),
                        List.of(principles, goals, architecture, research, decisions),
                        List.of("文档更新", "复盘记录"),
                        List.of("文档检查输出与复盘记录（file/note/command 证据）"),
                        auto("S8-A1", "相关文档已同步且占位符/无效引用检查通过"),
                        auto("S8-A2", "复盘记录包含收益、代价与遗留风险")));
                steps.add(finalStep(9, title, taskAccept, principles, goals, architecture, research, decisions));
            }
        }
        plan.steps = steps;
        return plan;
    }

    public static int stepCount(Level level) {
        return switch (level) {
            case L1 -> 2;
            case L2 -> 3;
            case L3 -> 5;
            case L4 -> 7;
            case L5 -> 9;
        };
    }

    private static PlanStep finalStep(int number, String title, List<AcceptanceCriterion> taskAccept,
                                      String principles, String goals, String architecture,
                                      String research, String decisions) {
        List<AcceptanceCriterion> copies = new ArrayList<>();
        boolean hasHuman = false;
        for (AcceptanceCriterion c : taskAccept) {
            copies.add(c.copy());
            if ("human".equals(c.mode)) {
                hasHuman = true;
            }
        }
        PlanStep step = step("S" + number, hasHuman ? "验收与人工交接" : "验收与交付",
                "逐项核对任务「" + title + "」的验收项与证据，完成交付交接。",
                List.of("逐项核对任务验收项，只引用真实、有效、未过期的证据。",
                        hasHuman ? "人工验收项必须交由人工负责人显式批准或拒绝，执行者不得代签。"
                                : "汇总所有验收项结果与证据。",
                        "记录变更摘要、验证结果与剩余风险。"),
                List.of(principles, goals, architecture, research, decisions),
                List.of("最终验收记录", "交付摘要"),
                List.of(hasHuman ? "最终验收证据与人工决策记录" : "最终验收证据（命令输出/检查结果/文件）"),
                copies.toArray(new AcceptanceCriterion[0]));
        step.humanApproval = hasHuman;
        return step;
    }

    private static PlanStep step(String id, String title, String objective, List<String> actions,
                                 List<String> inputs, List<String> deliverables, List<String> evidenceRequired,
                                 AcceptanceCriterion... criteria) {
        PlanStep step = new PlanStep();
        step.id = id;
        step.title = title;
        step.objective = objective;
        step.actions.addAll(actions);
        step.inputs.addAll(inputs);
        step.deliverables.addAll(deliverables);
        step.evidenceRequired.addAll(evidenceRequired);
        for (AcceptanceCriterion c : criteria) {
            step.acceptance.add(c);
        }
        return step;
    }

    private static AcceptanceCriterion auto(String id, String text) {
        return new AcceptanceCriterion(id, text, "auto", true);
    }

    private static String rubric(Level level) {
        return switch (level) {
            case L1 -> "L1 微改：单点、低风险、可快速回滚；完成最小实施自检与验收。";
            case L2 -> "L2 小改：范围清晰但需要定位与验证；包含分析、实施验证与验收。";
            case L3 -> "L3 标准：涉及目标/原则对齐与取舍；包含分析、研究决策、实施、验证与验收。";
            case L4 -> "L4 跨模块：跨组件或需要实证决策；包含基线、研究、设计评审、分阶段实施、集成验证、独立审查与人工验收。";
            case L5 -> "L5 高风险：高风险/长期影响；包含护栏、最低成本实验、ADR、回滚与可观测设计、分步实施、端到端与护栏验证、复盘及人工验收。";
        };
    }
}
