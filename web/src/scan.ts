/** Camera barcode scanning. The ZXing library is loaded only when scanning starts, so the app opens fast. */
export async function startScan(video: HTMLVideoElement, onCode: (code: string) => void): Promise<() => void> {
  const { BrowserMultiFormatReader, BarcodeFormat, DecodeHintType } = await import("@zxing/library");
  const hints = new Map<any, any>([[DecodeHintType.POSSIBLE_FORMATS,
    [BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E, BarcodeFormat.CODE_128]]]);
  const reader = new BrowserMultiFormatReader(hints, 250);
  await reader.decodeFromConstraints({ video: { facingMode: { ideal: "environment" } }, audio: false }, video,
    result => { if (result) onCode(result.getText()); });
  return () => reader.reset();
}
