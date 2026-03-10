import { useState } from 'react';
import { Bell, Mail, Slack, Plus, X, Save } from 'lucide-react';
import clsx from 'clsx';

interface AlertConfig {
  slackEnabled:      boolean;
  emailEnabled:      boolean;
  warningThreshold:  number;
  criticalThreshold: number;
  emailRecipients:   string[];
}

export function AlertConfigPanel() {
  const [config, setConfig] = useState<AlertConfig>({
    slackEnabled:      true,
    emailEnabled:      false,
    warningThreshold:  0.65,
    criticalThreshold: 0.85,
    emailRecipients:   ['ops-team@company.com'],
  });
  const [newEmail, setNewEmail]   = useState('');
  const [saved, setSaved]         = useState(false);

  function handleSave() {
    // In production: POST /api/config/alerts
    setSaved(true);
    setTimeout(() => setSaved(false), 2000);
  }

  function addEmail() {
    if (newEmail && newEmail.includes('@')) {
      setConfig(c => ({ ...c, emailRecipients: [...c.emailRecipients, newEmail] }));
      setNewEmail('');
    }
  }

  function removeEmail(email: string) {
    setConfig(c => ({ ...c, emailRecipients: c.emailRecipients.filter(e => e !== email) }));
  }

  return (
    <div className="space-y-6">
      <div className="flex items-center gap-2 mb-2">
        <Bell size={16} className="text-slate-400" />
        <h3 className="text-sm font-semibold text-slate-200">Alert Configuration</h3>
      </div>

      {/* Notification channels */}
      <div className="space-y-3">
        <p className="text-xs uppercase tracking-wider text-slate-500">Channels</p>

        <Toggle
          icon={<Slack size={14} />}
          label="Slack Notifications"
          sublabel="Post to webhook on anomaly"
          enabled={config.slackEnabled}
          onChange={v => setConfig(c => ({ ...c, slackEnabled: v }))}
        />

        <Toggle
          icon={<Mail size={14} />}
          label="Email Alerts"
          sublabel="Send email on critical anomalies"
          enabled={config.emailEnabled}
          onChange={v => setConfig(c => ({ ...c, emailEnabled: v }))}
        />
      </div>

      {/* Thresholds */}
      <div className="space-y-4">
        <p className="text-xs uppercase tracking-wider text-slate-500">Thresholds</p>

        <ThresholdSlider
          label="Warning threshold"
          value={config.warningThreshold}
          color="yellow"
          min={0.5}
          max={0.9}
          step={0.05}
          onChange={v => setConfig(c => ({ ...c, warningThreshold: v }))}
        />

        <ThresholdSlider
          label="Critical threshold"
          value={config.criticalThreshold}
          color="red"
          min={0.7}
          max={0.99}
          step={0.05}
          onChange={v => setConfig(c => ({ ...c, criticalThreshold: v }))}
        />
      </div>

      {/* Email recipients */}
      {config.emailEnabled && (
        <div className="space-y-2">
          <p className="text-xs uppercase tracking-wider text-slate-500">Email Recipients</p>
          <div className="space-y-1.5">
            {config.emailRecipients.map(email => (
              <div key={email} className="flex items-center justify-between bg-slate-800 rounded px-3 py-1.5">
                <span className="text-xs font-mono text-slate-300">{email}</span>
                <button onClick={() => removeEmail(email)} className="text-slate-600 hover:text-red-400 transition-colors">
                  <X size={12} />
                </button>
              </div>
            ))}
          </div>
          <div className="flex gap-2 mt-2">
            <input
              type="email"
              value={newEmail}
              onChange={e => setNewEmail(e.target.value)}
              placeholder="add@email.com"
              className="flex-1 bg-slate-800 border border-slate-700 rounded px-3 py-1.5 text-xs font-mono text-slate-200 placeholder-slate-600 focus:outline-none focus:border-blue-500"
              onKeyDown={e => e.key === 'Enter' && addEmail()}
            />
            <button
              onClick={addEmail}
              className="p-1.5 bg-slate-700 hover:bg-slate-600 rounded transition-colors text-slate-300"
            >
              <Plus size={14} />
            </button>
          </div>
        </div>
      )}

      {/* Save button */}
      <button
        onClick={handleSave}
        className={clsx(
          'w-full flex items-center justify-center gap-2 py-2 rounded-lg text-sm font-medium transition-all',
          saved
            ? 'bg-green-500/20 text-green-400 border border-green-500/30'
            : 'bg-blue-600 hover:bg-blue-500 text-white'
        )}
      >
        <Save size={14} />
        {saved ? 'Saved!' : 'Save Configuration'}
      </button>
    </div>
  );
}

function Toggle({ icon, label, sublabel, enabled, onChange }: {
  icon: React.ReactNode;
  label: string;
  sublabel: string;
  enabled: boolean;
  onChange: (v: boolean) => void;
}) {
  return (
    <div className="flex items-center justify-between bg-slate-800/60 rounded-lg p-3">
      <div className="flex items-center gap-2">
        <span className="text-slate-400">{icon}</span>
        <div>
          <p className="text-xs font-medium text-slate-200">{label}</p>
          <p className="text-[10px] text-slate-500">{sublabel}</p>
        </div>
      </div>
      <button
        onClick={() => onChange(!enabled)}
        className={clsx(
          'relative w-10 h-5 rounded-full transition-colors',
          enabled ? 'bg-blue-600' : 'bg-slate-700'
        )}
      >
        <div className={clsx(
          'absolute top-0.5 w-4 h-4 bg-white rounded-full shadow transition-transform',
          enabled ? 'translate-x-5' : 'translate-x-0.5'
        )} />
      </button>
    </div>
  );
}

function ThresholdSlider({ label, value, color, min, max, step, onChange }: {
  label: string;
  value: number;
  color: 'yellow' | 'red';
  min: number; max: number; step: number;
  onChange: (v: number) => void;
}) {
  const colorStyles = {
    yellow: 'text-yellow-400',
    red:    'text-red-400',
  };

  return (
    <div>
      <div className="flex justify-between mb-1">
        <span className="text-xs text-slate-400">{label}</span>
        <span className={clsx('text-xs font-mono font-bold', colorStyles[color])}>
          {(value * 100).toFixed(0)}%
        </span>
      </div>
      <input
        type="range"
        min={min} max={max} step={step}
        value={value}
        onChange={e => onChange(Number(e.target.value))}
        className="w-full h-1.5 rounded-lg appearance-none bg-slate-700 cursor-pointer accent-blue-500"
      />
    </div>
  );
}
