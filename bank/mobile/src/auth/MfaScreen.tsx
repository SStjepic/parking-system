import copy from '@/content/sr.json';
import { useRef, useState } from 'react';
import { Text, View } from 'react-native';
import { useAuth } from './AuthProvider';
import { Button } from '@/components/Button';
import { ErrorView } from '@/components/ErrorView';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { errorMessage } from '@/services/errors';
import { ui } from '@/theme/tokens';

export function MfaScreen() {
  const { finishMfa, cancelMfa } = useAuth();
  const [code, setCode] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const pending = useRef(false);

  async function submit() {
    if (pending.current) return;
    if (!/^\d{6}$/.test(code)) { setError(copy.errors.invalidCodeFormat); return; }
    pending.current = true;
    setBusy(true); setError(null);
    try { await finishMfa(code); setCode(''); }
    catch (cause) { setError(errorMessage(cause)); setCode(''); }
    finally { pending.current = false; setBusy(false); }
  }

  return <Screen>
    <View style={ui.row}><Text style={ui.title}>{copy.mfa.verifyTitle}</Text>
      <Text style={ui.subtitle}>{copy.mfa.verifySubtitle}</Text></View>
    <View style={ui.card}>
      <TextField label={copy.mfa.code} placeholder={copy.mfa.codePlaceholder} keyboardType="number-pad" maxLength={6}
        autoComplete="one-time-code" value={code} onChangeText={(value) => setCode(value.replace(/\D/g, ''))}
        editable={!busy} onSubmitEditing={() => void submit()} />
      <ErrorView message={error} />
      <Button title={copy.mfa.confirmSignIn} onPress={() => void submit()} loading={busy} />
      <Button title={copy.mfa.back} onPress={cancelMfa} secondary disabled={busy} />
    </View>
  </Screen>;
}
