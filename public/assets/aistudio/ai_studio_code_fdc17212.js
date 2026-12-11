rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {

    match /{document=**} {
      allow read, write: if false;
    }

    function isSignedIn() {
      return request.auth != null;
    }

    function isValidId(id) {
      return id is string && id.size() >= 1 && id.size() <= 128 && id.matches('^[a-zA-Z0-9_\\-]+$');
    }

    function incoming() {
      return request.resource.data;
    }

    function existing() {
      return resource.data;
    }

    function isValidString(val, minLen, maxLen) {
      return val is string && val.size() >= minLen && val.size() <= maxLen;
    }

    function isValidStringList(listVal, maxItems) {
      return listVal is list && listVal.size() <= maxItems && (listVal.size() == 0 || listVal[0] is string);
    }

    function isValidTimestamp(ts) {
      return ts is timestamp && ts <= request.time;
    }

    function isValidUserAccount(data) {
      return (!('userId' in data) || data.userId == null || isValidId(data.userId)) &&
             data.role in ['DOCTOR', 'LAB_PARTNER', 'PATIENT'] &&
             isValidString(data.name, 1, 120) &&
             (!('email' in data) || data.email == null || isValidString(data.email, 0, 200)) &&
             (!('phone' in data) || data.phone == null || isValidString(data.phone, 0, 40)) &&
             (!('photoUrl' in data) || data.photoUrl == null || isValidString(data.photoUrl, 0, 1000)) &&
             (!('fcmToken' in data) || data.fcmToken == null || isValidString(data.fcmToken, 0, 512)) &&
             (!('createdAt' in data) || data.createdAt == null || data.createdAt is int || data.createdAt is string || isValidTimestamp(data.createdAt)) &&
             isValidTimestamp(data.updatedAt);
    }

    function isValidDoctorProfile(data) {
      return isValidId(data.userId) &&
             isValidString(data.name, 1, 120) &&
             isValidString(data.clinicName, 1, 160) &&
             isValidString(data.clinicAddress, 1, 400) &&
             data.clinicLatitude is number && data.clinicLatitude >= -90 && data.clinicLatitude <= 90 &&
             data.clinicLongitude is number && data.clinicLongitude >= -180 && data.clinicLongitude <= 180 &&
             (!('qualifications' in data) || data.qualifications == null || (data.qualifications is string && data.qualifications.size() <= 200)) &&
             (!('specialization' in data) || data.specialization == null || (data.specialization is string && data.specialization.size() <= 160)) &&
             (!('shortTags' in data) || data.shortTags == null || (data.shortTags is list && data.shortTags.size() <= 20)) &&
             (!('experienceYears' in data) || data.experienceYears == null || (data.experienceYears is int && data.experienceYears >= 0 && data.experienceYears <= 80)) &&
             (!('regNumber' in data) || data.regNumber == null || (data.regNumber is string && data.regNumber.size() <= 100)) &&
             (!('about' in data) || data.about == null || (data.about is string && data.about.size() <= 2000)) &&
             (!('photoUrl' in data) || data.photoUrl == null || (data.photoUrl is string && data.photoUrl.size() <= 1000)) &&
             (!('cityArea' in data) || data.cityArea == null || (data.cityArea is string && data.cityArea.size() <= 120)) &&
             (!('feePhysical' in data) || data.feePhysical == null || (data.feePhysical is number && data.feePhysical >= 0 && data.feePhysical <= 100000)) &&
             (!('feeOnline' in data) || data.feeOnline == null || (data.feeOnline is number && data.feeOnline >= 0 && data.feeOnline <= 100000)) &&
             (!('rating' in data) || data.rating == null || (data.rating is number && data.rating >= 0 && data.rating <= 5)) &&
             (!('reviewCount' in data) || data.reviewCount == null || (data.reviewCount is int && data.reviewCount >= 0)) &&
             (!('verified' in data) || data.verified == null || data.verified is bool) &&
             (!('availableToday' in data) || data.availableToday == null || data.availableToday is bool) &&
             (!('supportsPhysical' in data) || data.supportsPhysical == null || data.supportsPhysical is bool) &&
             (!('supportsOnline' in data) || data.supportsOnline == null || data.supportsOnline is bool) &&
             (!('specializations' in data) || data.specializations == null || (data.specializations is list && data.specializations.size() <= 30)) &&
             (!('availableSlots' in data) || data.availableSlots == null || (data.availableSlots is list && data.availableSlots.size() <= 40)) &&
             (!('createdAt' in data) || data.createdAt == null || data.createdAt is int || data.createdAt is string || isValidTimestamp(data.createdAt)) &&
             isValidTimestamp(data.updatedAt);
    }

    function isValidDoctorUpdate(newData, oldData, uid) {
      return isValidDoctorProfile(newData) &&
             newData.userId == uid &&
             (!('userId' in oldData) || oldData.userId == null || newData.userId == oldData.userId) &&
             (!('createdAt' in oldData) || oldData.createdAt == null || newData.createdAt == oldData.createdAt) &&
             (((!('verified' in oldData) || oldData.verified == null) && (!('verified' in newData) || newData.verified == false)) ||
              ('verified' in oldData && oldData.verified != null && newData.verified == oldData.verified)) &&
             (((!('rating' in oldData) || oldData.rating == null) && (!('rating' in newData) || newData.rating == 0 || newData.rating == 0.0)) ||
              ('rating' in oldData && oldData.rating != null && newData.rating == oldData.rating)) &&
             (((!('reviewCount' in oldData) || oldData.reviewCount == null) && (!('reviewCount' in newData) || newData.reviewCount == 0)) ||
              ('reviewCount' in oldData && oldData.reviewCount != null && newData.reviewCount == oldData.reviewCount));
    }

    function isValidDoctorAvailability(data) {
      return isValidId(data.doctorId) &&
             (!('slotKey' in data) || isValidString(data.slotKey, 1, 160)) &&
             (!('date' in data) || isValidString(data.date, 0, 40)) &&
             (!('timeSlot' in data) || isValidString(data.timeSlot, 0, 40)) &&
             data.booked is bool &&
             data.bookingId is string && data.bookingId.size() <= 128 &&
             data.lockedByUid is string && data.lockedByUid.size() <= 128 &&
             isValidTimestamp(data.updatedAt);
    }

    function isValidBooking(data) {
      return isValidId(data.patientId) &&
             isValidId(data.doctorId) &&
             (!('doctorName' in data) || isValidString(data.doctorName, 0, 120)) &&
             isValidString(data.patientName, 1, 120) &&
             (!('patientAge' in data) || (data.patientAge is int && data.patientAge >= 0 && data.patientAge <= 150)) &&
             (!('patientGender' in data) || isValidString(data.patientGender, 0, 40)) &&
             (!('patientPhone' in data) || isValidString(data.patientPhone, 0, 40)) &&
             data.consultationType in ['ONLINE', 'PHYSICAL'] &&
             isValidString(data.appointmentDate, 1, 40) &&
             isValidString(data.timeSlot, 1, 40) &&
             (!('slotKey' in data) || isValidString(data.slotKey, 0, 160)) &&
             (!('symptoms' in data) || isValidString(data.symptoms, 0, 2000)) &&
             (!('medicalHistory' in data) || isValidString(data.medicalHistory, 0, 2000)) &&
             (!('attachmentUrls' in data) || isValidStringList(data.attachmentUrls, 20)) &&
             data.status in ['PENDING', 'ACCEPTED', 'COMPLETED', 'REJECTED', 'CANCELLED'] &&
             (!('rejectionReason' in data) || isValidString(data.rejectionReason, 0, 500)) &&
             (!('paymentStatus' in data) || isValidString(data.paymentStatus, 0, 40)) &&
             (!('fee' in data) || (data.fee is number && data.fee >= 0 && data.fee <= 100000)) &&
             (!('videoChannelName' in data) || isValidString(data.videoChannelName, 0, 160)) &&
             isValidTimestamp(data.createdAt) &&
             isValidTimestamp(data.updatedAt);
    }

    function isValidPrescription(data) {
      return isValidId(data.patientId) &&
             isValidId(data.doctorId) &&
             isValidId(data.bookingId) &&
             isValidString(data.doctorName, 1, 120) &&
             isValidString(data.title, 1, 200) &&
             isValidString(data.remedies, 1, 2000) &&
             isValidString(data.dosage, 1, 1000) &&
             (!('notes' in data) || isValidString(data.notes, 0, 2000)) &&
             (!('fileUrl' in data) || isValidString(data.fileUrl, 0, 1000)) &&
             isValidTimestamp(data.createdAt) &&
             isValidTimestamp(data.updatedAt);
    }

    function isValidLabPartnerProfile(data) {
      return isValidId(data.userId) &&
             isValidString(data.name, 1, 160) &&
             isValidString(data.address, 1, 400) &&
             (!('cityArea' in data) || data.cityArea == null || (data.cityArea is string && data.cityArea.size() <= 120)) &&
             data.latitude is number && data.latitude >= -90 && data.latitude <= 90 &&
             data.longitude is number && data.longitude >= -180 && data.longitude <= 180 &&
             (!('verified' in data) || data.verified == null || data.verified is bool) &&
             (!('rating' in data) || data.rating == null || (data.rating is number && data.rating >= 0 && data.rating <= 5)) &&
             (!('createdAt' in data) || data.createdAt == null || data.createdAt is int || data.createdAt is string || isValidTimestamp(data.createdAt)) &&
             isValidTimestamp(data.updatedAt);
    }

    function isValidLabPartnerUpdate(newData, oldData, uid) {
      return isValidLabPartnerProfile(newData) &&
             newData.userId == uid &&
             (!('userId' in oldData) || oldData.userId == null || newData.userId == oldData.userId) &&
             (!('createdAt' in oldData) || oldData.createdAt == null || newData.createdAt == oldData.createdAt) &&
             (((!('verified' in oldData) || oldData.verified == null) && (!('verified' in newData) || newData.verified == false)) ||
              ('verified' in oldData && oldData.verified != null && newData.verified == oldData.verified)) &&
             (((!('rating' in oldData) || oldData.rating == null) && (!('rating' in newData) || newData.rating == 0 || newData.rating == 0.0)) ||
              ('rating' in oldData && oldData.rating != null && newData.rating == oldData.rating));
    }

    function isValidLabBooking(data) {
      return isValidId(data.patientId) &&
             isValidId(data.labPartnerId) &&
             (!('labName' in data) || isValidString(data.labName, 0, 160)) &&
             isValidString(data.patientName, 1, 120) &&
             (!('patientPhone' in data) || isValidString(data.patientPhone, 0, 40)) &&
             (!('patientAddress' in data) || isValidString(data.patientAddress, 0, 400)) &&
             isValidString(data.testName, 1, 200) &&
             isValidString(data.pickupDate, 1, 40) &&
             isValidString(data.pickupSlot, 1, 40) &&
             (!('fee' in data) || (data.fee is number && data.fee >= 0 && data.fee <= 100000)) &&
             data.status in ['PENDING', 'ACCEPTED', 'SAMPLE_COLLECTED', 'COMPLETED', 'CANCELLED'] &&
             (!('reportUrl' in data) || isValidString(data.reportUrl, 0, 1000)) &&
             isValidTimestamp(data.createdAt) &&
             isValidTimestamp(data.updatedAt);
    }

    function isValidMedicalReport(data) {
      return isValidId(data.patientId) &&
             isValidId(data.uploadedByUid) &&
             data.uploaderRole in ['LAB_PARTNER', 'DOCTOR', 'PATIENT'] &&
             (!('labBookingId' in data) || isValidString(data.labBookingId, 0, 128)) &&
             (!('bookingId' in data) || isValidString(data.bookingId, 0, 128)) &&
             isValidString(data.title, 1, 200) &&
             isValidString(data.reportType, 1, 60) &&
             isValidString(data.fileUrl, 1, 1000) &&
             isValidString(data.fileName, 1, 255) &&
             (!('sharedWithDoctorIds' in data) || isValidStringList(data.sharedWithDoctorIds, 20)) &&
             isValidTimestamp(data.createdAt) &&
             isValidTimestamp(data.updatedAt);
    }

    function isValidNotification(data) {
      return isValidId(data.userId) &&
             isValidId(data.senderUid) &&
             isValidString(data.type, 1, 60) &&
             isValidString(data.title, 1, 160) &&
             isValidString(data.message, 1, 1000) &&
             (!('bookingId' in data) || isValidString(data.bookingId, 0, 128)) &&
             (!('labBookingId' in data) || isValidString(data.labBookingId, 0, 128)) &&
             (!('prescriptionId' in data) || isValidString(data.prescriptionId, 0, 128)) &&
             (!('reportId' in data) || isValidString(data.reportId, 0, 128)) &&
             data.read is bool &&
             isValidTimestamp(data.createdAt) &&
             isValidTimestamp(data.updatedAt);
    }

    match /users/{userId} {
      allow get: if isSignedIn() && isValidId(userId) && request.auth.uid == userId;
      allow list: if isSignedIn() && resource.data.userId == request.auth.uid;
      allow create: if isSignedIn() &&
                       isValidId(userId) &&
                       request.auth.uid == userId &&
                       incoming().userId == request.auth.uid &&
                       incoming().keys().hasAll(['userId', 'role', 'name', 'createdAt', 'updatedAt']) &&
                       isValidUserAccount(incoming());
      allow update: if isSignedIn() &&
                       isValidId(userId) &&
                       request.auth.uid == userId &&
                       isValidUserAccount(incoming()) &&
                       (!('userId' in incoming()) || incoming().userId == request.auth.uid) &&
                       (!('createdAt' in existing()) || existing().createdAt == null || incoming().createdAt == existing().createdAt);
      allow delete: if isSignedIn() && isValidId(userId) && request.auth.uid == userId;
    }

    match /doctors/{doctorId} {
      allow get, list: if isSignedIn();
      allow create: if isSignedIn() &&
                       isValidId(doctorId) &&
                       request.auth.uid == doctorId &&
                       incoming().userId == request.auth.uid &&
                       incoming().verified == false &&
                       (incoming().rating == 0 || incoming().rating == 0.0) &&
                       incoming().reviewCount == 0 &&
                       incoming().keys().hasAll(['userId', 'name', 'clinicName', 'clinicAddress', 'clinicLatitude', 'clinicLongitude', 'createdAt', 'updatedAt']) &&
                       isValidTimestamp(incoming().createdAt) &&
                       isValidDoctorProfile(incoming());
      allow update: if isSignedIn() &&
                       isValidId(doctorId) &&
                       request.auth.uid == doctorId &&
                       isValidDoctorUpdate(request.resource.data, resource.data, request.auth.uid);
      allow delete: if false;
    }

    match /doctorAvailability/{slotKey} {
      allow get, list: if isSignedIn();
      allow create: if isSignedIn() &&
                       isValidId(slotKey) &&
                       isValidDoctorAvailability(incoming()) &&
                       (incoming().doctorId == request.auth.uid || incoming().lockedByUid == request.auth.uid);
      allow update: if isSignedIn() &&
                       isValidId(slotKey) &&
                       isValidDoctorAvailability(incoming()) &&
                       incoming().doctorId == existing().doctorId &&
                       (
                         existing().doctorId == request.auth.uid ||
                         (existing().booked == false && incoming().lockedByUid == request.auth.uid) ||
                         existing().lockedByUid == request.auth.uid
                       ) &&
                       incoming().diff(existing()).affectedKeys().hasOnly(['booked', 'bookingId', 'lockedByUid', 'updatedAt']);
      allow delete: if false;
    }

    match /bookings/{bookingId} {
      allow get: if isSignedIn() && isValidId(bookingId) &&
                    (resource == null || resource.data.doctorId == request.auth.uid || resource.data.patientId == request.auth.uid);
      allow list: if isSignedIn() &&
                     (resource.data.doctorId == request.auth.uid || resource.data.patientId == request.auth.uid);
      allow create: if isSignedIn() &&
                       isValidId(bookingId) &&
                       incoming().patientId == request.auth.uid &&
                       incoming().status == 'PENDING' &&
                       isValidBooking(incoming());
      allow update: if isSignedIn() &&
                       isValidId(bookingId) &&
                       isValidBooking(incoming()) &&
                       incoming().patientId == existing().patientId &&
                       incoming().doctorId == existing().doctorId &&
                       incoming().createdAt == existing().createdAt &&
                       !(existing().status in ['COMPLETED', 'REJECTED', 'CANCELLED']) && (
                         (existing().doctorId == request.auth.uid &&
                          existing().status == 'PENDING' &&
                          incoming().status == 'ACCEPTED' &&
                          incoming().diff(existing()).affectedKeys().hasOnly(['status', 'videoChannelName', 'updatedAt'])) ||
                         (existing().doctorId == request.auth.uid &&
                          existing().status == 'PENDING' &&
                          incoming().status == 'REJECTED' &&
                          incoming().paymentStatus == 'REFUNDED' &&
                          incoming().diff(existing()).affectedKeys().hasOnly(['status', 'rejectionReason', 'paymentStatus', 'updatedAt'])) ||
                         (existing().doctorId == request.auth.uid &&
                          existing().status == 'ACCEPTED' &&
                          incoming().status == 'COMPLETED' &&
                          incoming().diff(existing()).affectedKeys().hasOnly(['status', 'updatedAt'])) ||
                         (existing().patientId == request.auth.uid &&
                          incoming().status == 'CANCELLED' &&
                          incoming().diff(existing()).affectedKeys().hasOnly(['status', 'updatedAt']))
                       );
      allow delete: if false;
    }

    match /prescriptions/{prescriptionId} {
      allow get: if isSignedIn() && isValidId(prescriptionId) &&
                    (resource == null || resource.data.doctorId == request.auth.uid || resource.data.patientId == request.auth.uid);
      allow list: if isSignedIn() &&
                     (resource.data.doctorId == request.auth.uid || resource.data.patientId == request.auth.uid);
      allow create: if isSignedIn() &&
                       isValidId(prescriptionId) &&
                       isValidPrescription(incoming()) &&
                       incoming().doctorId == request.auth.uid &&
                       incoming().keys().hasAll(['patientId', 'doctorId', 'bookingId', 'doctorName', 'title', 'remedies', 'dosage', 'createdAt', 'updatedAt']) &&
                       incoming().keys().hasOnly(['patientId', 'doctorId', 'bookingId', 'doctorName', 'title', 'remedies', 'dosage', 'notes', 'fileUrl', 'createdAt', 'updatedAt']) &&
                       exists(/databases/$(database)/documents/bookings/$(incoming().bookingId));
      allow update: if isSignedIn() &&
                       isValidId(prescriptionId) &&
                       isValidPrescription(incoming()) &&
                       existing().doctorId == request.auth.uid &&
                       incoming().doctorId == existing().doctorId &&
                       incoming().patientId == existing().patientId &&
                       incoming().bookingId == existing().bookingId &&
                       incoming().createdAt == existing().createdAt &&
                       incoming().diff(existing()).affectedKeys().hasOnly(['title', 'remedies', 'dosage', 'notes', 'fileUrl', 'updatedAt']);
      allow delete: if false;
    }

    match /labPartners/{labId} {
      allow get, list: if isSignedIn();
      allow create: if isSignedIn() &&
                       isValidId(labId) &&
                       request.auth.uid == labId &&
                       incoming().userId == request.auth.uid &&
                       incoming().verified == false &&
                       (incoming().rating == 0 || incoming().rating == 0.0) &&
                       incoming().keys().hasAll(['userId', 'name', 'address', 'latitude', 'longitude', 'createdAt', 'updatedAt']) &&
                       isValidTimestamp(incoming().createdAt) &&
                       isValidLabPartnerProfile(incoming());
      allow update: if isSignedIn() &&
                       isValidId(labId) &&
                       request.auth.uid == labId &&
                       isValidLabPartnerUpdate(request.resource.data, resource.data, request.auth.uid);
      allow delete: if false;
    }

    match /labBookings/{labBookingId} {
      allow get: if isSignedIn() && isValidId(labBookingId) &&
                    (resource == null || resource.data.labPartnerId == request.auth.uid || resource.data.patientId == request.auth.uid);
      allow list: if isSignedIn() &&
                     (resource.data.labPartnerId == request.auth.uid || resource.data.patientId == request.auth.uid);
      allow create: if isSignedIn() &&
                       isValidId(labBookingId) &&
                       incoming().patientId == request.auth.uid &&
                       incoming().status == 'PENDING' &&
                       isValidLabBooking(incoming());
      allow update: if isSignedIn() &&
                       isValidId(labBookingId) &&
                       isValidLabBooking(incoming()) &&
                       incoming().patientId == existing().patientId &&
                       incoming().labPartnerId == existing().labPartnerId &&
                       incoming().createdAt == existing().createdAt &&
                       !(existing().status in ['COMPLETED', 'CANCELLED']) && (
                         (existing().labPartnerId == request.auth.uid &&
                          existing().status == 'PENDING' &&
                          incoming().status in ['ACCEPTED', 'CANCELLED'] &&
                          incoming().diff(existing()).affectedKeys().hasOnly(['status', 'updatedAt'])) ||
                         (existing().labPartnerId == request.auth.uid &&
                          existing().status == 'ACCEPTED' &&
                          incoming().status in ['SAMPLE_COLLECTED', 'CANCELLED'] &&
                          incoming().diff(existing()).affectedKeys().hasOnly(['status', 'updatedAt'])) ||
                         (existing().labPartnerId == request.auth.uid &&
                          existing().status in ['ACCEPTED', 'SAMPLE_COLLECTED'] &&
                          incoming().status == 'COMPLETED' &&
                          incoming().diff(existing()).affectedKeys().hasOnly(['status', 'reportUrl', 'updatedAt'])) ||
                         (existing().patientId == request.auth.uid &&
                          incoming().status == 'CANCELLED' &&
                          incoming().diff(existing()).affectedKeys().hasOnly(['status', 'updatedAt']))
                       );
      allow delete: if false;
    }

    match /medicalReports/{reportId} {
      allow get, list: if isSignedIn() &&
                           (resource == null ||
                            resource.data.patientId == request.auth.uid ||
                            resource.data.uploadedByUid == request.auth.uid ||
                            ('sharedWithDoctorIds' in resource.data && request.auth.uid in resource.data.sharedWithDoctorIds) ||
                            exists(/databases/$(database)/documents/doctors/$(request.auth.uid)));
      allow create: if isSignedIn() &&
                       isValidId(reportId) &&
                       isValidMedicalReport(incoming()) &&
                       incoming().uploadedByUid == request.auth.uid &&
                       incoming().keys().hasAll(['patientId', 'uploadedByUid', 'uploaderRole', 'title', 'reportType', 'fileUrl', 'fileName', 'createdAt', 'updatedAt']) &&
                       incoming().keys().hasOnly(['patientId', 'uploadedByUid', 'uploaderRole', 'labBookingId', 'bookingId', 'title', 'reportType', 'fileUrl', 'fileName', 'sharedWithDoctorIds', 'createdAt', 'updatedAt']);
      allow update: if isSignedIn() &&
                       isValidId(reportId) &&
                       isValidMedicalReport(incoming()) &&
                       existing().patientId == request.auth.uid &&
                       incoming().patientId == existing().patientId &&
                       incoming().uploadedByUid == existing().uploadedByUid &&
                       incoming().createdAt == existing().createdAt &&
                       incoming().diff(existing()).affectedKeys().hasOnly(['sharedWithDoctorIds', 'updatedAt']);
      allow delete: if false;
    }

    match /notifications/{notificationId} {
      allow get: if isSignedIn() && isValidId(notificationId) &&
                    (resource == null || resource.data.userId == request.auth.uid);
      allow list: if isSignedIn() && resource.data.userId == request.auth.uid;
      allow create: if isSignedIn() &&
                       isValidId(notificationId) &&
                       isValidNotification(incoming()) &&
                       incoming().senderUid == request.auth.uid &&
                       incoming().read == false &&
                       incoming().keys().hasAll(['userId', 'senderUid', 'type', 'title', 'message', 'read', 'createdAt', 'updatedAt']) &&
                       incoming().keys().hasOnly(['userId', 'senderUid', 'type', 'title', 'message', 'bookingId', 'labBookingId', 'prescriptionId', 'reportId', 'read', 'createdAt', 'updatedAt']);
      allow update: if isSignedIn() &&
                       isValidId(notificationId) &&
                       isValidNotification(incoming()) &&
                       existing().userId == request.auth.uid &&
                       incoming().userId == existing().userId &&
                       incoming().senderUid == existing().senderUid &&
                       incoming().createdAt == existing().createdAt &&
                       incoming().diff(existing()).affectedKeys().hasOnly(['read', 'updatedAt']);
      allow delete: if false;
    }
  }
}