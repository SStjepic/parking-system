import copy from '@/content/sr.json';
import { useCallback, useEffect, useRef, useState } from 'react';
import { useFocusEffect } from 'expo-router';
import { CameraView, useCameraPermissions } from 'expo-camera';
import { AppState, Linking, StyleSheet, Text, View } from 'react-native';
import { Button } from '@/components/Button';
import { ErrorView } from '@/components/ErrorView';
import { LoadingView } from '@/components/LoadingView';
import { Screen } from '@/components/Screen';
import { usePaymentPreview } from '@/payments/usePaymentPreview';
import { colors, ui } from '@/theme/tokens';

export default function Scan() {
  const [permission, requestPermission, getPermission] = useCameraPermissions();
  const [active, setActive] = useState(false);
  const [scanned, setScanned] = useState(false);
  const [permissionError, setPermissionError] = useState<string | null>(null);
  const latch = useRef(false);
  const { busy, error, setError, previewQr } = usePaymentPreview();
  useFocusEffect(useCallback(() => {
    setActive(true); setScanned(false); latch.current = false;
    return () => { setActive(false); };
  }, []));
  useEffect(() => {
    const subscription = AppState.addEventListener('change', (state) => {
      if (state === 'active') void getPermission().catch(() => setPermissionError(copy.errors.cameraPermission));
    });
    return () => subscription.remove();
  }, [getPermission]);

  async function enableCamera() {
    setPermissionError(null);
    try {
      if (permission?.canAskAgain === false) await Linking.openSettings();
      else await requestPermission();
    } catch { setPermissionError(copy.errors.cameraSettings); }
  }

  return <Screen>
    <View style={ui.row}><Text style={ui.title}>{copy.scan.title}</Text>
      <Text style={ui.subtitle}>{copy.scan.subtitle}</Text></View>
    {!permission ? <LoadingView message={copy.scan.checkingPermission} />
        : !permission.granted ? <View style={ui.card}>
          <Text style={ui.heading}>{copy.scan.permissionTitle}</Text>
          <Text style={ui.body}>{copy.scan.permissionDescription}</Text>
          <Button title={permission.canAskAgain ? copy.scan.allowCamera : copy.scan.openSettings} onPress={() => void enableCamera()} />
        </View> : <View style={styles.cameraBox}>
          {active && !scanned && <CameraView style={StyleSheet.absoluteFill} facing="back"
            barcodeScannerSettings={{ barcodeTypes: ['qr'] }}
            onMountError={() => setPermissionError(copy.errors.cameraUnavailable)}
            onBarcodeScanned={({ data }) => {
              if (latch.current) return;
              latch.current = true; setScanned(true); void previewQr(data);
            }} />}
          <View pointerEvents="none" style={styles.frame} />
          {scanned && <Text style={styles.scanned}>{copy.scan.scanned}</Text>}
        </View>}
    {busy && <LoadingView message={copy.scan.checkingPayment} />}
    <ErrorView message={permissionError || error} />
    {scanned && !busy && <Button title={copy.scan.scanAgain} secondary onPress={() => {
      latch.current = false; setScanned(false); setError(null); setPermissionError(null);
    }} />}
  </Screen>;
}

const styles = StyleSheet.create({
  cameraBox: { height: 320, backgroundColor: colors.text, borderRadius: 22, overflow: 'hidden',
    alignItems: 'center', justifyContent: 'center' },
  frame: { width: 210, height: 210, borderRadius: 18, borderWidth: 3, borderColor: '#FFFFFF' },
  scanned: { position: 'absolute', color: '#FFFFFF', fontSize: 16 },
});
