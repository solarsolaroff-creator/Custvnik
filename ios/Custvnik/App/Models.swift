import Foundation

struct Student: Identifiable, Codable, Hashable {
    let id: String
    let name: String
}

struct Lesson: Identifiable, Codable, Hashable {
    let id: String
    let subject: String
    let time: String
    let room: String
    let homework: String
    let mark: String
}

struct Homework: Identifiable, Codable, Hashable {
    let id: String
    let subject: String
    let text: String
    let date: String
}

struct MarkItem: Identifiable, Codable, Hashable {
    let id: String
    let subject: String
    let marks: String
    let average: String
}
