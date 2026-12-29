import { Endpoints, reportAlert } from "../../lib/contract/contract";
import { reportThroughMenus } from "../../lib/bot/report-menus";
import { TOPOLOGY_NAMES, type ServerRole } from "../../lib/environment/state";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { needsMenus } from "../framework/applicability";
import { linkedOwnerBot } from "../join-support";
import { ownerSession } from "../session-support";

const REPORT_ALERT_TIMEOUT_MS = 15_000;
const PAPER_CORE_ROLES: readonly ServerRole[] = ["standalone", "remote-paper"];

export const report = defineScenario({
  name: "report",
  description: "a player files a report through the GUI, online staff get the in-game report alert, and the ticket is visible through the panel API",
  topologies: TOPOLOGY_NAMES,
  coverage: COVERAGE.everywhere,
  unsupportedBy: needsMenus,
  async run(t: ScenarioContext) {
    await t.step("the owner has a panel session", async () => ownerSession(t));
    const staff = await t.step("a linked staff member is online", async () => linkedOwnerBot(t));
    const reporter = await t.step("the reporter joins", async () => t.bot(t.playerName("Rep")));
    const target = await t.step("the reported player joins", async () => t.bot(t.playerName("RepT")));

    const staffSince = staff.lastSeq;
    const ticketId = await t.step("the report is submitted through the menus", async () => {
      const outcome = await reportThroughMenus(reporter, target.username);
      t.evidence("reporter chat", reporter.messagesSince(outcome.confirmedAfter).map((entry) => entry.text));
      return outcome.ticketId;
    });

    await t.step("online staff get the report alert in game", async () => {
      const alert = await staff.awaitMessage(reportAlert(reporter.username, target.username), REPORT_ALERT_TIMEOUT_MS, staffSince).catch(() => null);
      t.evidence("staff chat", staff.messagesSince(staffSince).map((entry) => entry.text));
      t.check("the staff member sees the new report", alert !== null);
      const core = t.env.server(t.env.state.coreServer);
      if (alert !== null && PAPER_CORE_ROLES.includes(core.role)) {
        t.check(`the alert names the server by its config.yml server.name ${core.name}`, alert.text.includes(` on ${core.name}`), alert.text);
      }
    });

    await t.step("the ticket is visible through the panel API", async () => {
      const result = await t.instance.api(Endpoints.ticket(ticketId));
      t.evidence("ticket", { status: result.status, body: result.json });
      t.check("GET ticket returns 200", result.status === 200, { status: result.status });
      t.check("the ticket references the reported player", result.text.toLowerCase().includes(target.username.toLowerCase()));
    });
  },
});
