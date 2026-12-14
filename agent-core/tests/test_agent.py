import unittest

from aura.agent import Agent, Approvals, Tool


class AgentTest(unittest.TestCase):
    def setUp(self):
        self.now = 1000.0
        self.sent = []
        self.replies = []
        self.approvals = Approvals(clock=lambda: self.now)
        self.agent = Agent(lambda messages: self.replies.pop(0), self.approvals)
        self.agent.register(Tool("send", lambda to: self.sent.append(to), sensitive=True))
        self.replies = [
            {"type": "tool_call", "name": "send", "arguments": {"to": "ahmed"}},
            {"type": "final", "content": "ok"},
        ]

    def test_nothing_runs_before_approval(self):
        self.assertEqual(self.agent.start("x")["status"], "waiting")
        self.assertEqual(self.sent, [])

    def test_approved_runs_once(self):
        pending = self.agent.start("x")
        self.assertTrue(self.approvals.decide(pending["request_id"], True))
        self.assertEqual(self.agent.resume(pending["state"])["status"], "done")
        self.replies = [{"type": "final", "content": "ok"}]
        self.agent.resume(pending["state"])
        self.assertEqual(self.sent, ["ahmed"])

    def test_changed_arguments_are_denied(self):
        pending = self.agent.start("x")
        self.approvals.decide(pending["request_id"], True)
        pending["state"]["call"][1] = {"to": "someone else"}
        self.agent.resume(pending["state"])
        self.assertEqual(self.sent, [])

    def test_rejected_and_expired(self):
        pending = self.agent.start("x")
        self.now += 601
        self.assertFalse(self.approvals.decide(pending["request_id"], True))
        self.agent.resume(pending["state"])
        self.assertEqual(self.sent, [])

    def test_unknown_tool_blocked(self):
        self.replies[0] = {"type": "tool_call", "name": "rm", "arguments": {}}
        self.assertEqual(self.agent.start("x")["status"], "done")
        self.assertEqual(self.sent, [])


if __name__ == "__main__":
    unittest.main()
