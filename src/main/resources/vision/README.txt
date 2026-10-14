Pretrained OpenCV face models used by com.festaura.vision.OpenCvFaceAnalyzer.
Source: https://github.com/opencv/opencv_zoo (models/face_detection_yunet, models/face_recognition_sface)
Licences: YuNet is MIT; SFace is Apache-2.0 (see the opencv_zoo repository).

face_detection_yunet_2023mar.onnx    232,589 bytes  sha256 8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4
face_recognition_sface_2021dec.onnx  38,696,353 bytes  sha256 0ba9fbfa01b5270c96627c4ef784da859931e02f04419c829e83484087c34e79

Changing the recognition model invalidates every stored encoding (face_encodings.encoding_data starts
with "SFACE1:"); bump that prefix in FaceMatcher and have participants re-upload their photo.
