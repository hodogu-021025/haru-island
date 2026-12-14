// CloudFront Function. 기본(*) 경로의 viewer request에만 붙인다. /api/*, /ws*, /oauth2/*, /login/oauth2/*에는 붙이지 않는다.
//
// React Router의 주소(/island, /invite/abc)는 S3에 파일이 없어서 새로고침하면 404가 난다.
// 마지막 조각에 확장자가 없는 주소를 /index.html로 바꿔 준다.
//
// CloudFront의 "사용자 지정 오류 응답"으로 하지 않는 이유: 그 설정은 배포 전체에 걸려서 /api가 돌려주는
// 401·403·404까지 index.html(200)로 바뀌고, 토큰 재발급과 권한 오류 처리가 모두 깨진다.
function handler(event) {
  var request = event.request;
  var lastSegment = request.uri.substring(request.uri.lastIndexOf('/') + 1);
  if (lastSegment.indexOf('.') === -1) {
    request.uri = '/index.html';
  }
  return request;
}
